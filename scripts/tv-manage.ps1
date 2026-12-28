<#
.SYNOPSIS
    Xiaomi-TV-Optimizer v2.2 | 跨品牌智能电视一键去广告、流畅提速与开源全家桶优化工具（小米优先）
.DESCRIPTION
    自动识别电视品牌并加载 profiles\*.json（小米/红米优先深度适配，自动覆盖海信/TCL/创维与通用 Android TV）：
      - [1] full-optimize : 一键深度优化与彻底去广告（装最新全家桶 + 彻底关广告/遥测/推送 + 关动画提速 + 启 Aerial 无广告桌面）
      - [2] native-clean  : 原生洁净模式（保留原厂桌面与必要功能，彻底停用/强停广告与无关插件 + 清广告缓存）
      - [3] aerial        : Aerial 无广告桌面模式（启用/修复 Aerial 桌面守护 + ADB 常开 + 清广告缓存）
      - [4] clean-ads     : 仅彻底关闭广告与清缓存（不切换桌面）
      - [5] boost         : 一键流畅加速（关动画 + 清系统缓存 + 强停冗余后台 + 禁广告唤醒）
      - [6] install-suite : 仅安装/更新最新开源无广告全家桶（Aerial + LiteCast + MYTV + TVBoxOSC + SmartTube + 可选 FlClash）
      - [7] full-rollback : 100% 可逆完全还原出厂状态（关闭 Aerial 守护 + 一键恢复全部系统包）
#>
param(
    [ValidateSet('menu', 'full-optimize', 'native-clean', 'aerial', 'clean-ads', 'boost', 'install-suite', 'full-rollback')]
    [string]$Mode = 'menu',
    [string]$TvIp = '',
    [string]$Profile = '',
    [string]$WorkDir = ''
)

$ErrorActionPreference = 'Continue'
if ([string]::IsNullOrWhiteSpace($WorkDir)) {
    $WorkDir = Split-Path -Parent $PSScriptRoot
}

. (Join-Path $PSScriptRoot 'common-adb.ps1')

$UpdateCheckScript = Join-Path $PSScriptRoot 'check-update.mjs'
$InstallSuiteScript = Join-Path $PSScriptRoot 'install-tv-suite.ps1'

Write-Host "====================================================================" -ForegroundColor Cyan
Write-Host "  Xiaomi-TV-Optimizer v2.2 | 跨品牌智能电视深度去广告与提速工具" -ForegroundColor Cyan
Write-Host "  （小米/红米优先深度适配 · 自动兼容海信/TCL/创维/通用 Android TV）" -ForegroundColor Gray
Write-Host "====================================================================" -ForegroundColor Cyan

if ((Get-Command node -ErrorAction SilentlyContinue) -and (Test-Path $UpdateCheckScript)) {
    & node $UpdateCheckScript 2>$null
}

$AdbPath = Resolve-AdbPath -WorkDir $WorkDir
if (-not $AdbPath) { exit 1 }

$ipInfo = Resolve-TvIp -TvIp $TvIp -WorkDir $WorkDir
$Target = $ipInfo.Target

Write-Host "`n[连接] 正在连接电视 $Target ..." -ForegroundColor Cyan
$dev = Connect-TvAdb -Adb $AdbPath -Target $Target
if (-not $dev) { exit 1 }
Save-TvNetworkState -IpInfo $ipInfo

$tvProfile = Resolve-TvProfile -DeviceInfo $dev -WorkDir $WorkDir -ForceProfile $Profile
$installedSet = Get-InstalledPackageSet -Adb $AdbPath -Target $Target

$adPkgs = @($tvProfile.adAndTelemetryPackages | Where-Object { $_ -and $installedSet.Contains($_) })
$bloatPkgs = @($tvProfile.optionalBloatPackages | Where-Object { $_ -and $installedSet.Contains($_) })
$allAdAndBloat = @($adPkgs + $bloatPkgs | Select-Object -Unique)
$stockLaunchers = @($tvProfile.stockLaunchers | Where-Object { $_ -and $installedSet.Contains($_) })
$whitelist = @($tvProfile.essentialWhitelist)

Write-Host "    命中品牌配置：$($tvProfile.displayName) [profiles\$($tvProfile.id).json]" -ForegroundColor Green
Write-Host "    扫描结果：本机命中 $($adPkgs.Count) 个广告/遥测包 + $($bloatPkgs.Count) 个无关插件包" -ForegroundColor Gray

function Remove-FromColonList([string]$raw, [string]$item) {
    if ([string]::IsNullOrWhiteSpace($raw) -or $raw -eq 'null') { return '' }
    $parts = $raw -split ':' | Where-Object { $_ -and ($_ -ne $item) }
    return ($parts -join ':')
}

function Add-ToColonList([string]$raw, [string]$item) {
    if ([string]::IsNullOrWhiteSpace($raw) -or $raw -eq 'null') { return $item }
    $parts = @($raw -split ':' | Where-Object { $_ })
    if ($parts -notcontains $item) { $parts += $item }
    return ($parts -join ':')
}

function Disable-AerialGuard {
    Write-Host "`n[桌面] 关闭 Aerial 桌面守护（保留原有语音/无障碍服务）..." -ForegroundColor Cyan
    & $AdbPath -s $Target shell am broadcast -a app.orchard.tv.CONFIG -n app.orchard.tv/.guard.ConfigReceiver --ez keep_adb true --ez own_screensaver false 2>&1 | Out-Null

    $nl = ((& $AdbPath -s $Target shell settings get secure enabled_notification_listeners 2>&1) -join '').Trim()
    $newNl = Remove-FromColonList $nl 'app.orchard.tv/app.orchard.tv.guard.RevivalListener'
    if ([string]::IsNullOrWhiteSpace($newNl)) {
        & $AdbPath -s $Target shell settings delete secure enabled_notification_listeners 2>&1 | Out-Null
    } else {
        & $AdbPath -s $Target shell "settings put secure enabled_notification_listeners '$newNl'" 2>&1 | Out-Null
    }

    $acc = ((& $AdbPath -s $Target shell settings get secure enabled_accessibility_services 2>&1) -join '').Trim()
    $newAcc = Remove-FromColonList $acc 'app.orchard.tv/app.orchard.tv.guard.HomeGuardService'
    if ([string]::IsNullOrWhiteSpace($newAcc)) {
        & $AdbPath -s $Target shell settings delete secure enabled_accessibility_services 2>&1 | Out-Null
    } else {
        & $AdbPath -s $Target shell "settings put secure enabled_accessibility_services '$newAcc'" 2>&1 | Out-Null
    }

    & $AdbPath -s $Target shell am force-stop app.orchard.tv 2>&1 | Out-Null
    Write-Host "    Aerial 守护已关闭（已保留 ADB 常开与原有无障碍服务）。" -ForegroundColor Green
}

function Enable-AerialGuard {
    $hasAerial = ((& $AdbPath -s $Target shell pm path app.orchard.tv 2>&1) -join '').Trim()
    if ($hasAerial -notmatch 'package:') {
        Write-Host "    [提示] 本机尚未安装 Aerial TV，请先选择安装开源全家桶。" -ForegroundColor Yellow
        return $false
    }
    Write-Host "`n[桌面] 启用/修复 Aerial 无广告桌面守护、电池白名单与 ADB 常开..." -ForegroundColor Cyan
    & $AdbPath -s $Target shell dumpsys deviceidle whitelist +app.orchard.tv 2>&1 | Out-Null

    $nl = ((& $AdbPath -s $Target shell settings get secure enabled_notification_listeners 2>&1) -join '').Trim()
    $newNl = Add-ToColonList $nl 'app.orchard.tv/app.orchard.tv.guard.RevivalListener'
    & $AdbPath -s $Target shell "settings put secure enabled_notification_listeners '$newNl'" 2>&1 | Out-Null

    $acc = ((& $AdbPath -s $Target shell settings get secure enabled_accessibility_services 2>&1) -join '').Trim()
    $newAcc = Add-ToColonList $acc 'app.orchard.tv/app.orchard.tv.guard.HomeGuardService'
    & $AdbPath -s $Target shell "settings put secure enabled_accessibility_services '$newAcc'" 2>&1 | Out-Null
    & $AdbPath -s $Target shell settings put secure accessibility_enabled 1 2>&1 | Out-Null

    & $AdbPath -s $Target shell am broadcast -a app.orchard.tv.CONFIG -n app.orchard.tv/.guard.ConfigReceiver --ez keep_adb true 2>&1 | Out-Null
    & $AdbPath -s $Target shell am start -W -n app.orchard.tv/.MainActivity 2>&1 | Out-Null
    Write-Host "    Aerial 无广告桌面与守护已启用并切回前台！" -ForegroundColor Green
    return $true
}

function Disable-AdsAndClean {
    Write-Host "`n[去广告] 彻底关闭本机命中的广告、遥测与无关插件，并清理广告缓存..." -ForegroundColor Cyan
    $disabledOk = 0
    $suppressedOk = 0

    foreach ($pkg in $allAdAndBloat) {
        if (Test-IsProtectedSystemPackage -Pkg $pkg -Whitelist $whitelist) {
            Write-Host "    [白名单保护跳过] $pkg" -ForegroundColor DarkGray
            continue
        }
        if ($dev.Sdk -ge 24) {
            $res = (& $AdbPath -s $Target shell pm disable-user --user 0 $pkg 2>&1) -join ' '
            if ($res -match 'disabled') { $disabledOk++ }
        }
        & $AdbPath -s $Target shell appops set $pkg WAKE_LOCK ignore 2>&1 | Out-Null
        & $AdbPath -s $Target shell am force-stop $pkg 2>&1 | Out-Null
        $suppressedOk++
    }

    if ($dev.Sdk -ge 24) {
        Write-Host "    Android $($dev.Sdk) 支持 100% 可逆停用：已彻底停用 $disabledOk / $($allAdAndBloat.Count) 个广告与无关插件，并全面禁止后台唤醒。" -ForegroundColor Green
    } else {
        Write-Host "    Android 6 (SDK $($dev.Sdk)) 非 root 限制 pm disable-user：已对全部 $suppressedOk 个广告/插件执行 WAKE_LOCK ignore + 强停（绝不卸载，100% 安全）。" -ForegroundColor Yellow
    }

    $cleanedCount = 0
    foreach ($d in @($tvProfile.adCacheDirs)) {
        if ([string]::IsNullOrWhiteSpace($d)) { continue }
        $exists = (& $AdbPath -s $Target shell "if [ -e '$d' ]; then echo EXISTS; fi" 2>&1) -join ''
        if ($exists -match 'EXISTS') {
            & $AdbPath -s $Target shell "rm -rf '$d'" 2>&1 | Out-Null
            Write-Host "    已清理广告缓存：$d" -ForegroundColor Gray
            $cleanedCount++
        }
    }
    Write-Host "    广告缓存清理完成（本次命中 $cleanedCount 个目录）。" -ForegroundColor Green
}

function Restore-EssentialNative {
    Write-Host "`n[还原必要组件] 确保原厂桌面与系统必要功能全部启用..." -ForegroundColor Cyan
    $toEnable = @($stockLaunchers + $whitelist | Select-Object -Unique)
    if ($dev.Sdk -ge 24) {
        foreach ($pkg in $toEnable) {
            if ($installedSet.Contains($pkg)) {
                & $AdbPath -s $Target shell pm enable --user 0 $pkg 2>&1 | Out-Null
            }
        }
    }
    & $AdbPath -s $Target shell input keyevent KEYCODE_HOME 2>&1 | Out-Null
    Write-Host "    已切回原厂桌面（必要功能均正常保留）。" -ForegroundColor Green
}

function Invoke-PerformanceBoost {
    Write-Host "`n[加速] 关闭窗口/过渡动画、释放系统缓存、强停冗余后台并限制广告唤醒..." -ForegroundColor Cyan
    & $AdbPath -s $Target shell "settings put global window_animation_scale 0; settings put global transition_animation_scale 0; settings put global animator_duration_scale 0; pm trim-caches 2000M; am kill-all 2>/dev/null" 2>&1 | Out-Null
    foreach ($p in @($tvProfile.idleBackgroundPackages)) {
        if ($p -and $installedSet.Contains($p)) {
            & $AdbPath -s $Target shell am force-stop $p 2>&1 | Out-Null
        }
    }
    Disable-AdsAndClean
    $mem = (& $AdbPath -s $Target shell "cat /proc/meminfo | grep MemAvailable" 2>&1) -join ''
    Write-Host "    流畅加速完成！当前可用内存：$($mem.Trim())" -ForegroundColor Green
}

function Invoke-FullOptimize {
    # 1. 安装开源无广告全家桶（Aerial + LiteCast + FongMi/TVBox）
    & $InstallSuiteScript -Adb $AdbPath -Target $Target -DeviceInfo $dev -WorkDir $WorkDir

    # 2. 启用 Aerial 无广告桌面守护与 ADB 常开
    $aerialReady = Enable-AerialGuard

    # 3. 彻底关闭广告/遥测/无关插件 + 关动画提速 + 清缓存
    Invoke-PerformanceBoost

    # 4. 防变砖确认节点：仅在 Android 7+、存在原厂桌面且用户遥控器实测 Aerial 正常后，才询问是否停用原厂桌面
    if ($aerialReady -and ($dev.Sdk -ge 24) -and ($stockLaunchers.Count -gt 0)) {
        Write-Host "`n[防变砖安全确认] 请现在拿起电视遥控器确认：" -ForegroundColor Yellow
        Write-Host "  1. 电视屏幕已正常显示 Aerial 无广告桌面；" -ForegroundColor Yellow
        Write-Host "  2. 按一次「主页键」能正常留在或切回 Aerial 桌面。" -ForegroundColor Yellow
        $ans = (Read-Host "确认 Aerial 新桌面完全正常后，是否同时可逆停用原厂桌面 ($($stockLaunchers -join ', ')) 以彻底释放内存？[y/N]").Trim()
        if ($ans -match '^[Yy]') {
            foreach ($sl in $stockLaunchers) {
                $r = (& $AdbPath -s $Target shell pm disable-user --user 0 $sl 2>&1) -join ' '
                Write-Host "    [停用原厂桌面] $sl -> $r" -ForegroundColor Green
            }
        } else {
            Write-Host "    已保留原厂桌面（由 Aerial 守护自动接管，随时可切换）。" -ForegroundColor Gray
        }
    }
}

function Invoke-FullRollback {
    Disable-AerialGuard
    Write-Host "`n[完全还原] 正在 100% 恢复原厂桌面与全部已停用组件..." -ForegroundColor Cyan
    $allPkgs = @($stockLaunchers + $whitelist + $allAdAndBloat | Select-Object -Unique)
    foreach ($pkg in $allPkgs) {
        if ($installedSet.Contains($pkg)) {
            & $AdbPath -s $Target shell appops set $pkg WAKE_LOCK default 2>&1 | Out-Null
            & $AdbPath -s $Target shell pm enable --user 0 $pkg 2>&1 | Out-Null
        }
    }
    & $AdbPath -s $Target shell "settings put global window_animation_scale 1; settings put global transition_animation_scale 1; settings put global animator_duration_scale 1" 2>&1 | Out-Null
    & $AdbPath -s $Target shell input keyevent KEYCODE_HOME 2>&1 | Out-Null
    Write-Host "    全部组件与动画已 100% 还原并切回原厂桌面。" -ForegroundColor Green
}

# === 交互菜单 ===
if ($Mode -eq 'menu') {
    Write-Host "`n  [1] 一键深度优化与彻底去广告（推荐新电视首次使用：装开源全家桶 + 关全部广告 + 提速 + Aerial 桌面）" -ForegroundColor Green
    Write-Host "  [2] 原生洁净模式（保留原厂桌面与必要功能，彻底停用/强停广告与无关插件 + 清缓存）"
    Write-Host "  [3] Aerial 无广告桌面模式（启用/修复 Aerial 桌面守护 + ADB 常开 + 清广告缓存）"
    Write-Host "  [4] 仅彻底关闭广告与清缓存（不切换桌面）"
    Write-Host "  [5] 一键流畅加速（关动画 + 清系统缓存 + 强停冗余后台 + 禁广告唤醒）"
    Write-Host "  [6] 仅安装/更新最新开源全家桶（Aerial + LiteCast + MYTV + TVBoxOSC + SmartTube + 可选 FlClash）"
    Write-Host "  [7] 100% 完全还原出厂状态（关闭 Aerial 守护 + 恢复全部系统组件与动画）"
    Write-Host "  [0] 退出"
    $choice = (Read-Host "`n请输入数字 [0-7]").Trim()
    switch ($choice) {
        '1' { $Mode = 'full-optimize' }
        '2' { $Mode = 'native-clean' }
        '3' { $Mode = 'aerial' }
        '4' { $Mode = 'clean-ads' }
        '5' { $Mode = 'boost' }
        '6' { $Mode = 'install-suite' }
        '7' { $Mode = 'full-rollback' }
        default { & $AdbPath disconnect 2>&1 | Out-Null; Write-Host "已退出。"; exit 0 }
    }
}

switch ($Mode) {
    'full-optimize' { Invoke-FullOptimize }
    'native-clean'  { Disable-AerialGuard; Disable-AdsAndClean; Restore-EssentialNative }
    'aerial'        { Enable-AerialGuard | Out-Null; Disable-AdsAndClean }
    'clean-ads'     { Disable-AdsAndClean }
    'boost'         { Invoke-PerformanceBoost }
    'install-suite' { & $InstallSuiteScript -Adb $AdbPath -Target $Target -DeviceInfo $dev -WorkDir $WorkDir }
    'full-rollback' { Invoke-FullRollback }
}

Write-Host "`n[完成] 已自动断开 ADB 连接。" -ForegroundColor Gray
& $AdbPath disconnect 2>&1 | Out-Null
Write-Host "全部操作完成！" -ForegroundColor Green
