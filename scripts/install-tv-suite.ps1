<#
.SYNOPSIS
    智能电视开源无广告全家桶一键安装脚本（离线 apks\ 优先命中 + 缺失/换架构自动从 GitHub Releases 下载）
.DESCRIPTION
    根据目标电视的 Android SDK 版本与 CPU 架构（32/64 位）自动部署：
      1. Aerial TV（pengchujin/aerial-tv）：极简无广告桌面，老人友好
      2. LiteCast（Jaqennn/LiteCast）：无广告 AirPlay / DLNA 投屏接收端（自动加入电池优化白名单）
      3. 影视端自动分流：
         - Android 7.0+ (SDK >= 24)：自动安装 FongMi/TV (leanback 对应 32/64 位架构)
         - Android 6.0 及以下 (SDK <= 23)：自动安装 TVBoxOSC (java32 兼容版)
#>
param(
    [string]$Adb,
    [string]$Target,
    $DeviceInfo,
    [string]$WorkDir = ''
)

$ErrorActionPreference = 'Continue'
if ([string]::IsNullOrWhiteSpace($WorkDir)) { $WorkDir = Split-Path -Parent $PSScriptRoot }
$ApksDir = Join-Path $WorkDir 'apks'
if (-not (Test-Path $ApksDir)) { New-Item -ItemType Directory -Path $ApksDir -Force | Out-Null }

function Install-GitHubApk {
    param(
        [string]$Name,
        [string]$PackageName,
        [string]$LocalFilter,
        [string]$Repo,
        [string]$AssetRegex,
        [string]$FallbackRegex = '\.apk$'
    )

    $installed = ((& $Adb -s $Target shell pm path $PackageName 2>&1) -join '').Trim()
    if ($installed -match 'package:') {
        Write-Host "    [已安装] $Name ($PackageName)，跳过。" -ForegroundColor Green
        return $true
    }

    $apkFile = $null
    if ($LocalFilter) {
        $hit = Get-ChildItem -Path $ApksDir -Filter $LocalFilter -ErrorAction SilentlyContinue |
            Sort-Object LastWriteTime -Descending | Select-Object -First 1
        if ($hit) {
            $apkFile = $hit.FullName
            Write-Host "    [本地命中] $Name -> $($hit.Name)" -ForegroundColor Green
        }
    }

    if (-not $apkFile) {
        Write-Host "    [在线下载] 正在从 GitHub ($Repo) 获取最新 $Name ..." -ForegroundColor Cyan
        [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
        try {
            $rel = Invoke-RestMethod -Uri "https://api.github.com/repos/$Repo/releases/latest" -Headers @{ 'User-Agent' = 'Xiaomi-TV-Optimizer' } -TimeoutSec 20
            $asset = $rel.assets | Where-Object { $_.name -match $AssetRegex } | Select-Object -First 1
            if (-not $asset -and $FallbackRegex) {
                $asset = $rel.assets | Where-Object { $_.name -match $FallbackRegex } | Select-Object -First 1
            }
            if (-not $asset) { throw "未找到匹配 $AssetRegex 的 APK" }
            $apkFile = Join-Path $ApksDir $asset.name
            Write-Host "    下载 $($asset.name) ($([Math]::Round($asset.size/1MB,1)) MB)..." -ForegroundColor Gray
            Invoke-WebRequest -Uri $asset.browser_download_url -OutFile $apkFile -UseBasicParsing
        } catch {
            Write-Host "    [跳过] $Name 下载失败：$($_.Exception.Message)" -ForegroundColor Yellow
            Write-Host "           可手动下载至 apks\ 目录：https://github.com/$Repo/releases" -ForegroundColor Gray
            return $false
        }
    }

    Write-Host "    [安装中] 正在安装 $Name ..." -ForegroundColor Cyan
    $out = (& $Adb -s $Target install -r $apkFile 2>&1) -join "`n"
    if ($out -match 'Success') {
        Write-Host "    [成功] $Name 安装完成！" -ForegroundColor Green
        return $true
    } else {
        Write-Host "    [失败] $Name 安装失败：$out" -ForegroundColor Yellow
        return $false
    }
}

Write-Host "`n[全家桶] 正在按架构 ($($DeviceInfo.Abi) / Android SDK $($DeviceInfo.Sdk)) 检查并安装开源无广告套件..." -ForegroundColor Cyan

# 1. Aerial TV 无广告桌面
Install-GitHubApk -Name 'Aerial TV 无广告桌面' -PackageName 'app.orchard.tv' `
    -LocalFilter 'aerial*.apk' -Repo 'pengchujin/aerial-tv' -AssetRegex 'aerial-standard\.apk$' | Out-Null

# 2. LiteCast 无广告投屏接收端
$liteOk = Install-GitHubApk -Name 'LiteCast 无广告投屏' -PackageName 'io.github.litecast' `
    -LocalFilter 'LiteCast*.apk' -Repo 'Jaqennn/LiteCast' -AssetRegex 'LiteCast.*\.apk$'
if ($liteOk) {
    & $Adb -s $Target shell dumpsys deviceidle whitelist +io.github.litecast 2>&1 | Out-Null
}

# 3. 影视端自动按 Android 版本与架构分流
$isArm64 = ($DeviceInfo.Abi -match 'arm64')
if ($DeviceInfo.Sdk -ge 24) {
    $fmArch = if ($isArm64) { 'arm64_v8a' } else { 'armeabi_v7a' }
    Write-Host "    检测到 Android 7.0+ (SDK $($DeviceInfo.Sdk))，自动优选现代影视端 FongMi/TV (leanback-$fmArch)..." -ForegroundColor Cyan
    Install-GitHubApk -Name "FongMi/TV 影视 ($fmArch)" -PackageName 'com.fongmi.android.tv' `
        -LocalFilter "FongMi-TV-*leanback*$fmArch*.apk" -Repo 'FongMi/TV' -AssetRegex "leanback.*$fmArch.*\.apk$" `
        -FallbackRegex 'leanback.*\.apk$' | Out-Null
} else {
    Write-Host "    检测到 Android 6 及以下 (SDK $($DeviceInfo.Sdk))，自动优选高兼容版 TVBoxOSC (java32)..." -ForegroundColor Cyan
    Install-GitHubApk -Name 'TVBoxOSC 兼容版' -PackageName 'com.github.tvbox.osc.jun' `
        -LocalFilter 'TVBox*java32*.apk' -Repo 'j4Uq/TVBoxOSC' -AssetRegex 'java32\.apk$' | Out-Null
}

# 4. 通用免 Root 电视小工具（一键清理 + MYTV 双栈直播源自动刷新，Android 5.0+）
Install-GitHubApk -Name '一键清理 (通用免 Root)' -PackageName 'com.tvoptimizer.cleaner' `
    -LocalFilter 'TvCleaner.apk' -Repo 'MightyNight/Xiaomi-TV-Optimizer' -AssetRegex '^TvCleaner\.apk$' | Out-Null

$updOk = Install-GitHubApk -Name '更新直播源 (MYTV 双栈免 Root)' -PackageName 'com.tvoptimizer.mytvupdater' `
    -LocalFilter 'MytvLiveUpdater.apk' -Repo 'MightyNight/Xiaomi-TV-Optimizer' -AssetRegex '^MytvLiveUpdater\.apk$'
if ($updOk) {
    & $Adb -s $Target shell pm grant com.tvoptimizer.mytvupdater android.permission.READ_EXTERNAL_STORAGE 2>&1 | Out-Null
    & $Adb -s $Target shell pm grant com.tvoptimizer.mytvupdater android.permission.WRITE_EXTERNAL_STORAGE 2>&1 | Out-Null
}

Write-Host "    [提示] 直播软件 mytv-android 与本地极速直播源（默认直进直播频道）请运行 Update-Live-TV.bat 一键部署！" -ForegroundColor Cyan
