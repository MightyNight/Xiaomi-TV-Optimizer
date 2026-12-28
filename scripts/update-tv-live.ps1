<#
.SYNOPSIS
    智能电视直播源一键部署与更新工具（仅配置 mytv-android，保留 IPv4+IPv6 双栈且 IPv6 优先，自动拉取 GitHub 最新版）
.DESCRIPTION
    适用场景：给家里老旧电视或父母家智能电视一键配置/定期更新直播源（支持电信/联通/移动宽带，全国任意城市）：
      1. 自动检测 ADB（缺失可一键从 Google 官方下载便携版）并引导填入当前局域网下的电视 IP
      2. 自动检查 GitHub 最新版 mytv-android；若未安装或版本落后，则按电视 32/64 位架构自动下载并覆盖更新
      3. 自动识别当前公网 IP 所在省市与 IPv6 状态（无公网 IPv6 自动跳过 IPv6 源）；100 并发测速，每台保留最快 3 条线路（IPv6 优先）
      4. 仅推送至 /sdcard/tvbox/live.m3u 并通过 :10591 接口写入 mytv-android 硬件匹配最佳配置（流畅优先 + 最大显示效果）
#>
param(
    [string]$TvIp = '',
    [string]$City = '',
    [string]$Province = '',
    [string]$WorkDir = '',
    [switch]$KeepDashboard,
    [switch]$BootLaunch,
    [switch]$SkipAppUpdate
)

$ErrorActionPreference = 'Continue'
if ([string]::IsNullOrWhiteSpace($WorkDir)) {
    $WorkDir = Split-Path -Parent $PSScriptRoot
}

. (Join-Path $PSScriptRoot 'common-adb.ps1')

$CleanScript = Join-Path $WorkDir 'scripts\clean-cn-tv.mjs'
$UpdateCheckScript = Join-Path $WorkDir 'scripts\check-update.mjs'
$M3uFile = Join-Path $WorkDir 'output\cn_mainstream_tv.m3u'
$ApksDir = Join-Path $WorkDir 'apks'

if (-not (Test-Path $ApksDir)) { New-Item -ItemType Directory -Path $ApksDir -Force | Out-Null }

Write-Host "================================================================" -ForegroundColor Cyan
Write-Host "   Xiaomi-TV-Optimizer | MYTV 直播一键部署与 IPv6 优先测速更新" -ForegroundColor Cyan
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

# === 步骤 3：自动检查 GitHub 最新版 mytv-android（缺失或落后自动更新） ===
Write-Host "`n[3/5] 正在检查 mytv-android (com.github.mytv.android) 版本..." -ForegroundColor Cyan
$installedVer = Get-InstalledAppVersion -Adb $Adb -Target $Target -PackageName 'com.github.mytv.android'
$archTag = if ($dev.Abi -match 'arm64') { 'arm64-v8a' } else { 'armeabi-v7a' }
$needInstall = $null -eq $installedVer
$apkToInstall = $null

[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
$remoteRel = $null
if (-not $SkipAppUpdate) {
    try {
        $remoteRel = Invoke-RestMethod -Uri 'https://api.github.com/repos/mytv-android/mytv-android/releases/latest' `
            -Headers @{ 'User-Agent' = 'Xiaomi-TV-Optimizer' } -TimeoutSec 15
    } catch {
        Write-Host "    [提示] 查询 GitHub 最新版失败（将使用本地缓存或保留已装版本）：$($_.Exception.Message)" -ForegroundColor Yellow
    }
}

if ($installedVer) {
    if ($remoteRel -and (Test-IsRemoteVersionNewer -InstalledVer $installedVer -RemoteTag $remoteRel.tag_name)) {
        Write-Host "    发现新版 mytv-android：$installedVer -> $($remoteRel.tag_name)，准备自动更新..." -ForegroundColor Yellow
        $needInstall = $true
    } else {
        Write-Host "    已安装 mytv-android ($installedVer)，已是最新或离线保留。" -ForegroundColor Green
    }
} else {
    Write-Host "    未检测到 mytv-android，准备按电视架构 ($archTag) 自动安装..." -ForegroundColor Yellow
}

if ($needInstall) {
    if ($remoteRel) {
        $asset = $remoteRel.assets | Where-Object { $_.name -match "$archTag.*original\.apk$" } | Select-Object -First 1
        if (-not $asset) { $asset = $remoteRel.assets | Where-Object { $_.name -match 'all.*original\.apk$' } | Select-Object -First 1 }
        if ($asset) {
            $candidatePath = Join-Path $ApksDir $asset.name
            if (-not (Test-Path $candidatePath) -or ((Get-Item $candidatePath).Length -ne $asset.size)) {
                Write-Host "    正在从 GitHub 下载 $($asset.name) ($([Math]::Round($asset.size/1MB,1)) MB)..." -ForegroundColor Cyan
                try {
                    Invoke-WebRequest -Uri $asset.browser_download_url -OutFile $candidatePath -UseBasicParsing
                } catch {
                    Write-Host "    [警告] 下载失败，尝试回退本地缓存：$($_.Exception.Message)" -ForegroundColor Yellow
                }
            }
            if (Test-Path $candidatePath) { $apkToInstall = $candidatePath }
        }
    }

    if (-not $apkToInstall) {
        $localApk = Get-ChildItem -Path $ApksDir -Filter "mytv-android-tv-*$archTag*original.apk" -ErrorAction SilentlyContinue |
            Sort-Object LastWriteTime -Descending | Select-Object -First 1
        if ($localApk) {
            $apkToInstall = $localApk.FullName
            Write-Host "    命中本地离线安装包：$($localApk.Name)" -ForegroundColor Green
        }
    }

    if (-not $apkToInstall) {
        Write-Host "    [错误] 无法获取 mytv-android 安装包，请检查网络或手动放入 apks\ 目录：" -ForegroundColor Red
        Write-Host "           https://github.com/mytv-android/mytv-android/releases" -ForegroundColor Yellow
        & $Adb disconnect 2>&1 | Out-Null
        exit 1
    }

    Write-Host "    正在向电视安装/更新 mytv-android（约 30~60 秒）..." -ForegroundColor Cyan
    $instOut = (& $Adb -s $Target install -r $apkToInstall 2>&1) -join "`n"
    if ($instOut -notmatch 'Success') {
        Write-Host "    [安装失败] 输出：$instOut" -ForegroundColor Red
        & $Adb disconnect 2>&1 | Out-Null
        exit 1
    }
    Write-Host "    mytv-android 安装/更新成功！" -ForegroundColor Green
}

# === 步骤 4：按当前 IP 所在城市与宽带网络并发测速清洗最新直播源（IPv4+IPv6 双栈，IPv6 优先） ===
Write-Host "`n[4/5] 正在自动识别省市并并发测速清洗「央视 + 卫视 + 本地台」（IPv4+IPv6，IPv6 优先，约 20~40 秒）..." -ForegroundColor Cyan
$cleanArgs = @($CleanScript, '--max-per-channel', '3')
if (-not [string]::IsNullOrWhiteSpace($City)) { $cleanArgs += @('--city', $City) }
if (-not [string]::IsNullOrWhiteSpace($Province)) { $cleanArgs += @('--province', $Province) }
& node @cleanArgs

if (-not (Test-Path $M3uFile) -or ((Get-Item $M3uFile).Length -lt 200)) {
    Write-Host "    [错误] 未生成有效的 M3U 清单，请检查网络连接。" -ForegroundColor Red
    & $Adb disconnect 2>&1 | Out-Null
    exit 1
}

$chCount = (Get-Content $M3uFile -Encoding UTF8 | Where-Object { $_ -match '^#EXTINF:' } | ForEach-Object {
    if ($_ -match ',([^,]+)$') { $Matches[1].Trim() }
} | Select-Object -Unique).Count
$linkCount = (Get-Content $M3uFile -Encoding UTF8 | Where-Object { $_ -match '^#EXTINF:' }).Count
Write-Host "    测速清洗完成：共优选出 $chCount 个频道 / $linkCount 条线路（IPv6 优先）！" -ForegroundColor Green

# === 步骤 5：仅推送至 /sdcard/tvbox/live.m3u 并写入 mytv-android 硬件最佳配置 ===
Write-Host "`n[5/5] 正在推送直播源并写入 mytv-android 硬件最佳配置（$($dev.Tier) 档 / $($dev.MemTotalMb)MB / SDK $($dev.Sdk)）..." -ForegroundColor Cyan
& $Adb -s $Target shell pm grant com.github.mytv.android android.permission.READ_EXTERNAL_STORAGE 2>&1 | Out-Null
& $Adb -s $Target shell mkdir -p /sdcard/tvbox 2>&1 | Out-Null
& $Adb -s $Target push $M3uFile /sdcard/tvbox/live.m3u 2>&1 | Out-Null

# 拉起 mytv-android 确保局域网管理端口 10591 已启动
& $Adb -s $Target shell am start -W -n com.github.mytv.android/.MainActivity 2>&1 | Out-Null
Start-Sleep -Seconds 5

$sourceLabel = "本地双栈优选源(${chCount}台)"
$setStartupLive = if ($KeepDashboard) { 'false' } else { 'true' }
$setBootLaunch = if ($BootLaunch) { 'true' } else { 'false' }
$loadTimeoutMs = if ($dev.Tier -eq 'low') { 8000 } elseif ($dev.Tier -eq 'mid') { 9000 } else { 10000 }
$retryCount = if ($dev.Tier -eq 'low') { 4 } else { 3 }
$retryInterval = if ($dev.Tier -eq 'low') { 800 } else { 1000 }
$renderMode = 'SURFACE_VIEW'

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
  cfg.iptvSourceCacheTime = 0;
  cfg.iptvSimilarChannelMerge = true;
  cfg.iptvChannelLogoProvider = 'https://live.fanmingming.cn/tv/{name|uppercase}.png';
  cfg.appAgreementAgreed = true;
  // 流畅优先 + 最大显示效果（按设备分档自动匹配）
  cfg.globalVideoPlayerCore = 'MEDIA3';
  cfg.videoPlayerRenderMode = '${renderMode}';
  cfg.videoPlayerStopPreviousMediaItem = true;
  cfg.uiShowChannelPreview = false;
  cfg.uiListAnimation = false;
  cfg.videoPlayerLoadTimeout = ${loadTimeoutMs};
  cfg.networkRetryCount = ${retryCount};
  cfg.networkRetryInterval = ${retryInterval};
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
  console.log('    MYTV API 写入结果：HTTP ' + r2.status + ' | core=MEDIA3 | render=${renderMode} | startup=' + cfg.appStartupScreen + ' | timeout=${loadTimeoutMs}ms');
})();
"@

& node -e $nodeUpdate

if ($dev.IsAmlogic) {
    Write-Host "    [Amlogic 芯片提示] 检测到平台 $($dev.Platform)：若个别频道出现有声黑屏，长按 OK 在播放器设置内切换软解或 IJK 内核即可。" -ForegroundColor Yellow
}

& $Adb -s $Target shell am force-stop com.github.mytv.android 2>&1 | Out-Null
Start-Sleep -Seconds 1
& $Adb -s $Target shell am start -W -n com.github.mytv.android/.MainActivity 2>&1 | Out-Null
& $Adb disconnect 2>&1 | Out-Null

Write-Host "`n================================================================" -ForegroundColor Green
Write-Host "  全部完成！已仅配置 mytv-android -> $($dev.Model) ($TvIp)" -ForegroundColor Green
Write-Host "  当前优选：$chCount 个频道 / $linkCount 条线路（IPv6 优先 · /sdcard/tvbox/live.m3u）" -ForegroundColor Green
Write-Host "  已自动断开 ADB 连接，现在可直接用电视遥控器看直播！" -ForegroundColor Green
Write-Host "================================================================" -ForegroundColor Green
