<#
.SYNOPSIS
    智能电视直播源一键部署与更新工具（自动按 IP 匹配本地频道 + 自动装 mytv-android + 宽带测速清洗 + 自动配置）
.DESCRIPTION
    适用场景：给家里老旧电视或父母家智能电视一键配置/定期更新直播源（支持电信/联通/移动宽带，全国任意城市）：
      1. 自动检测 ADB（缺失可一键从 Google 官方下载便携版）并引导填入当前局域网下的电视 IP
      2. 自动检查电视是否已安装 mytv-android（未安装则按电视 32/64 位架构自动从 GitHub Releases 下载并安装）
      3. 自动识别当前公网 IP 所在省市（也可通过 -City / -Province 指定），100 并发测速清洗「高清央视 + 主流卫视 + 当地本地台」
      4. 自动推送至电视 /sdcard/tvbox/live.m3u，并自动写入 mytv-android 配置（含台标与 EPG）后重载生效
#>
param(
    [string]$TvIp = '',
    [string]$City = '',
    [string]$Province = '',
    [string]$WorkDir = '',
    [switch]$KeepDashboard,
    [switch]$BootLaunch
)

$ErrorActionPreference = 'Continue'
if ([string]::IsNullOrWhiteSpace($WorkDir)) {
    $WorkDir = Split-Path -Parent $PSScriptRoot
}

. (Join-Path $PSScriptRoot 'common-adb.ps1')

$CleanScript = Join-Path $WorkDir 'scripts\clean-cn-tv.mjs'
$BuildTvboxScript = Join-Path $WorkDir 'scripts\build-tvbox-local.mjs'
$UpdateCheckScript = Join-Path $WorkDir 'scripts\check-update.mjs'
$M3uFile = Join-Path $WorkDir 'output\cn_mainstream_tv.m3u'
$ApksDir = Join-Path $WorkDir 'apks'

if (-not (Test-Path $ApksDir)) { New-Item -ItemType Directory -Path $ApksDir -Force | Out-Null }

Write-Host "================================================================" -ForegroundColor Cyan
Write-Host "   Xiaomi-TV-Optimizer | 智能电视直播一键部署与测速更新工具" -ForegroundColor Cyan
Write-Host "================================================================" -ForegroundColor Cyan

# 非阻塞在线版本更新提醒（24 小时缓存，离线自动跳过）
if ((Get-Command node -ErrorAction SilentlyContinue) -and (Test-Path $UpdateCheckScript)) {
    & node $UpdateCheckScript 2>$null
}

if (-not (Get-Command node -ErrorAction SilentlyContinue)) {
    Write-Host "[错误] 未检测到 Node.js（需要 Node.js 18+），请先安装：https://nodejs.org/" -ForegroundColor Red
    exit 1
}

$Adb = Resolve-AdbPath -WorkDir $WorkDir
if (-not $Adb) { exit 1 }

# === 步骤 1：自动检测当前网络并引导填入电视 IP ===
Write-Host "`n[1/5] 正在检测当前局域网环境..." -ForegroundColor Cyan
$ipInfo = Resolve-TvIp -TvIp $TvIp -WorkDir $WorkDir
$TvIp = $ipInfo.TvIp
$Target = $ipInfo.Target
Write-Host "    目标电视：$Target" -ForegroundColor Green

# === 步骤 2：连接电视 ADB ===
Write-Host "`n[2/5] 正在连接电视 ADB ($Target) ..." -ForegroundColor Cyan
$dev = Connect-TvAdb -Adb $Adb -Target $Target
if (-not $dev) { exit 1 }
Save-TvNetworkState -IpInfo $ipInfo

# === 步骤 3：自动检测电视是否已安装 mytv-android，未安装则按架构自动下载并安装 ===
Write-Host "`n[3/5] 正在检查电视是否已安装 mytv-android (com.github.mytv.android) ..." -ForegroundColor Cyan
$mytvPath = ((& $Adb -s $Target shell pm path com.github.mytv.android 2>&1) -join '').Trim()
if ($mytvPath -match 'package:') {
    Write-Host "    已安装 mytv-android，跳过安装步骤。" -ForegroundColor Green
} else {
    Write-Host "    未检测到 mytv-android，准备按电视架构 ($($dev.Abi)) 自动安装..." -ForegroundColor Yellow
    $archTag = if ($dev.Abi -match 'arm64') { 'arm64-v8a' } else { 'armeabi-v7a' }

    $localApk = Get-ChildItem -Path $ApksDir -Filter "mytv-android-tv-*$archTag*original.apk" -ErrorAction SilentlyContinue |
        Sort-Object LastWriteTime -Descending | Select-Object -First 1

    if ($localApk) {
        $apkToInstall = $localApk.FullName
        Write-Host "    命中本地离线安装包：$($localApk.Name)" -ForegroundColor Green
    } else {
        Write-Host "    正在从 GitHub 下载最新 $archTag 版 mytv-android ..." -ForegroundColor Cyan
        [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
        try {
            $rel = Invoke-RestMethod -Uri 'https://api.github.com/repos/mytv-android/mytv-android/releases/latest' -Headers @{ 'User-Agent' = 'Xiaomi-TV-Optimizer' } -TimeoutSec 20
            $asset = $rel.assets | Where-Object { $_.name -match "$archTag.*original\.apk$" } | Select-Object -First 1
            if (-not $asset) { $asset = $rel.assets | Where-Object { $_.name -match 'all.*original\.apk$' } | Select-Object -First 1 }
            if (-not $asset) { throw "未在最新 Release 中找到匹配 $archTag 的 APK" }
            $apkToInstall = Join-Path $ApksDir $asset.name
            Write-Host "    下载 $($asset.name) ($([Math]::Round($asset.size/1MB,1)) MB)..." -ForegroundColor Gray
            Invoke-WebRequest -Uri $asset.browser_download_url -OutFile $apkToInstall -UseBasicParsing
        } catch {
            Write-Host "    [错误] 自动下载 mytv-android 失败：$($_.Exception.Message)" -ForegroundColor Red
            Write-Host "    也可手动下载后放入 apks\ 目录：https://github.com/mytv-android/mytv-android/releases" -ForegroundColor Yellow
            & $Adb disconnect 2>&1 | Out-Null
            exit 1
        }
    }

    Write-Host "    正在向电视安装 mytv-android（约 30~60 秒）..." -ForegroundColor Cyan
    $instOut = (& $Adb -s $Target install -r $apkToInstall 2>&1) -join "`n"
    if ($instOut -notmatch 'Success') {
        Write-Host "    [安装失败] 输出：$instOut" -ForegroundColor Red
        & $Adb disconnect 2>&1 | Out-Null
        exit 1
    }
    Write-Host "    mytv-android 安装成功！" -ForegroundColor Green
}

# === 步骤 4：按当前 IP 所在城市与宽带网络并发测速清洗最新直播源 ===
Write-Host "`n[4/5] 正在自动识别所在城市并并发测速清洗「央视 + 卫视 + 本地台」（约 20~40 秒）..." -ForegroundColor Cyan
$cleanArgs = @($CleanScript)
if (-not [string]::IsNullOrWhiteSpace($City)) { $cleanArgs += @('--city', $City) }
if (-not [string]::IsNullOrWhiteSpace($Province)) { $cleanArgs += @('--province', $Province) }
& node @cleanArgs

if (-not (Test-Path $M3uFile) -or ((Get-Item $M3uFile).Length -lt 200)) {
    Write-Host "    [错误] 未生成有效的 M3U 清单，请检查网络连接。" -ForegroundColor Red
    & $Adb disconnect 2>&1 | Out-Null
    exit 1
}

if (Test-Path $BuildTvboxScript) {
    & node $BuildTvboxScript | Out-Null
}
$targetM3u = Join-Path $WorkDir 'output\tvbox\live.m3u'
if (-not (Test-Path $targetM3u)) { $targetM3u = $M3uFile }

$chCount = (Get-Content $targetM3u -Encoding UTF8 | Where-Object { $_ -match '^#EXTINF:' }).Count
Write-Host "    测速清洗完成：共优选出 $chCount 个当前网络秒开频道！" -ForegroundColor Green

# === 步骤 5：推送至 /sdcard/tvbox/live.m3u 并自动配置 mytv-android ===
Write-Host "`n[5/5] 正在推送直播源至电视 /sdcard/tvbox/ 并自动配置 mytv-android ..." -ForegroundColor Cyan
& $Adb -s $Target shell pm grant com.github.mytv.android android.permission.READ_EXTERNAL_STORAGE 2>&1 | Out-Null
& $Adb -s $Target shell mkdir -p /sdcard/tvbox 2>&1 | Out-Null
& $Adb -s $Target push $targetM3u /sdcard/tvbox/live.m3u 2>&1 | Out-Null

# 同步推送给 TVBox 共用（若已安装）
$targetTxt = Join-Path $WorkDir 'output\tvbox\live.txt'
if (Test-Path $targetTxt) {
    & $Adb -s $Target push $targetTxt /sdcard/tvbox/live.txt 2>&1 | Out-Null
}

# 拉起 mytv-android 确保局域网管理端口 10591 已启动
& $Adb -s $Target shell am start -W -n com.github.mytv.android/.MainActivity 2>&1 | Out-Null
Start-Sleep -Seconds 5

$sourceLabel = "本地极速优选源(${chCount}台)"
$setStartupLive = if ($KeepDashboard) { 'false' } else { 'true' }
$setBootLaunch = if ($BootLaunch) { 'true' } else { 'false' }
$nodeUpdate = @"
(async () => {
  const base = 'http://${TvIp}:10591';
  const r1 = await fetch(base + '/api/configs', { signal: AbortSignal.timeout(6000) });
  const cfg = await r1.json();
  const template = (cfg.iptvSourceList && cfg.iptvSourceList.value && cfg.iptvSourceList.value[0]) || {
    sourceType: 1, aggregateSources: [], mac: null, userName: null, password: null,
    format: null, transformJs: null, protocol: null, port: null, httpUserAgent: null,
    httpHeaders: null, httpProxy: null, epg: null, disableChannelPreview: false,
    disableDelayDetection: false, autoRefresh: 0
  };
  const srcObj = {
    ...template,
    name: '${sourceLabel}',
    url: '/storage/emulated/0/tvbox/live.m3u',
    sourceType: 1,
    epg: 'https://live.fanmingming.cn/e.xml'
  };
  const existing = (cfg.iptvSourceList && cfg.iptvSourceList.value)
    ? cfg.iptvSourceList.value.filter(s => s.url !== srcObj.url)
    : [];
  cfg.iptvSourceList = { value: [srcObj, ...existing] };
  cfg.iptvSourceCurrentIdx = 0;
  cfg.iptvChannelLogoProvider = 'https://live.fanmingming.cn/tv/{name|uppercase}.png';
  if (${setStartupLive}) {
    cfg.appStartupScreen = 'Live';
  }
  if (${setBootLaunch}) {
    cfg.appBootLaunch = true;
  }
  const r2 = await fetch(base + '/api/configs', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json; charset=utf-8' },
    body: JSON.stringify(cfg),
    signal: AbortSignal.timeout(6000)
  });
  console.log('    MYTV API 写入结果：HTTP ' + r2.status + ' | appStartupScreen=' + cfg.appStartupScreen + ' | appBootLaunch=' + cfg.appBootLaunch);
})();
"@

& node -e $nodeUpdate

& $Adb -s $Target shell am force-stop com.github.mytv.android 2>&1 | Out-Null
Start-Sleep -Seconds 1
& $Adb -s $Target shell am start -W -n com.github.mytv.android/.MainActivity 2>&1 | Out-Null
& $Adb disconnect 2>&1 | Out-Null

Write-Host "`n================================================================" -ForegroundColor Green
Write-Host "  全部完成！已为 $($dev.Model) ($TvIp) 部署并配置好 mytv-android" -ForegroundColor Green
Write-Host "  当前优选频道：$chCount 个（路径：/sdcard/tvbox/live.m3u）" -ForegroundColor Green
Write-Host "  已自动断开 ADB 连接，现在可直接用电视遥控器看直播！" -ForegroundColor Green
Write-Host "================================================================" -ForegroundColor Green
