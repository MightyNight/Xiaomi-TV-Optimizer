<#
.SYNOPSIS
    小米电视一键连接与模式切换脚本（原生洁净模式 / Aerial 无广告模式 / 流畅加速 / 清广告缓存 / 完全还原）
.DESCRIPTION
    - 自动识别局域网段并引导填入电视 IP（同网段下次直接回车复用），缺失 ADB 时可一键官方下载
    - 模式 1 (native-clean)：还原小米原生桌面及必要功能（应用商店/米家/小爱/投屏/HDMI），同时保持广告/遥测插件停用或强停+清缓存
    - 模式 2 (aerial)：一键启用/修复 Aerial 开源桌面守护 + ADB 常开 + 清理广告缓存
    - 模式 3 (clean-ads)：不切换桌面，仅强停广告进程并清理广告缓存
    - 模式 4 (boost)：一键流畅加速（关闭动画 + 清缓存 + 强停冗余后台 + 禁止广告唤醒）
    - 模式 5 (full-rollback)：一键完全还原所有系统组件并关闭 Aerial 守护
#>
param(
    [ValidateSet('menu', 'native-clean', 'aerial', 'full-rollback', 'clean-ads', 'boost')]
    [string]$Mode = 'menu',
    [string]$TvIp = '',
    [string]$WorkDir = ''
)

$ErrorActionPreference = 'Continue'
if ([string]::IsNullOrWhiteSpace($WorkDir)) {
    $WorkDir = Split-Path -Parent $PSScriptRoot
}

. (Join-Path $PSScriptRoot 'common-adb.ps1')

$AdbPath = Resolve-AdbPath -WorkDir $WorkDir
if (-not $AdbPath) { exit 1 }

# === 包名分组定义 ===
$EssentialNativePackages = @(
    'com.mitv.tvhome',                         # 小米原生桌面 (PatchWall)
    'com.xiaomi.mitv.appstore',                # 小米应用商店
    'com.xiaomi.smarthome.tv.service',         # 米家电视智能家居助手
    'com.xiaomi.mitv.tvmanager',               # 电视管家（原生设置/测速入口依赖）
    'com.xiaomi.voicecontrol',                 # 小爱语音助手
    'com.xiaomi.mitv.settings',                # 系统设置
    'com.xiaomi.mitv.systemui',                # 系统 UI
    'com.xiaomi.mitv.remotecontroller.service',# 蓝牙遥控器服务
    'com.xiaomi.miplay',                       # 小米投屏
    'com.xiaomi.mitv.smartshare',              # 无线投屏
    'com.duokan.airkan.tvbox',                 # 投屏服务
    'com.xiaomi.mi_connect_service',           # 小米互联通信
    'com.droidlogic.tvinput',                  # HDMI 信号源
    'com.xiaomi.mitv.tvplayer'                 # 电视播放底层
)

$AdAndBloatPackages = @(
    'com.miui.systemAdSolution',               # 系统广告引擎（核心）
    'com.miui.tv.analytics',                   # 行为统计与广告追踪
    'com.xiaomi.statistic',                    # 数据上报
    'com.xiaomi.tvqs',                         # 质量监控与日志上报
    'com.xiaomi.mitv.tvpush.tvpushservice',    # 消息推送弹窗
    'com.mitv.cloudcontrol',                   # 云控静默下发
    'com.duokan.videodaily',                   # 今日头屏
    'com.mitv.screensaver',                    # 智能屏保广告
    'com.xiaomi.mibox.lockscreen',             # 画报/锁屏广告
    'com.mitv.shoplugin',                      # 商城购物插件
    'com.xiaomi.mitv.payment',                 # 支付组件
    'com.xiaomi.mitv.pay',                     # 支付底层
    'com.xiaomi.gamecenter.sdk.service.mibox', # 游戏中心 SDK
    'cleantools.mitv.com.tvcleantools',        # 冗余清理工具
    'com.xiaomi.mitv.upgrade',                 # 系统更新弹窗
    'com.xiaomi.mitv.karaoke.service',         # K 歌插件
    'com.xm.webcontent'                        # 推广网页容器
)

$AdCacheDirs = @(
    '/sdcard/miad',
    '/sdcard/MIUI/ad',
    '/sdcard/ad',
    '/sdcard/Android/data/com.miui.systemAdSolution',
    '/sdcard/Android/data/com.miui.tv.analytics',
    '/sdcard/Android/data/com.xiaomi.statistic',
    '/sdcard/Android/data/com.xiaomi.mitv.tvpush.tvpushservice',
    '/sdcard/Android/data/com.mitv.cloudcontrol',
    '/sdcard/Android/data/com.duokan.videodaily',
    '/sdcard/Android/data/com.mitv.screensaver',
    '/sdcard/Android/data/com.xiaomi.mibox.lockscreen',
    '/sdcard/Android/data/com.mitv.tvhome/cache'
)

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
    Write-Host "`n[2] 关闭 Aerial 桌面守护（保留小爱语音等原有无障碍服务）..." -ForegroundColor Cyan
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
    Write-Host "    Aerial 守护已关闭（已保留 ADB 常开设置与小爱语音服务）。" -ForegroundColor Green
}

function Enable-AerialGuard {
    Write-Host "`n[2] 启用/修复 Aerial 开源桌面守护与 ADB 常开..." -ForegroundColor Cyan
    $nl = ((& $AdbPath -s $Target shell settings get secure enabled_notification_listeners 2>&1) -join '').Trim()
    $newNl = Add-ToColonList $nl 'app.orchard.tv/app.orchard.tv.guard.RevivalListener'
    & $AdbPath -s $Target shell "settings put secure enabled_notification_listeners '$newNl'" 2>&1 | Out-Null

    $acc = ((& $AdbPath -s $Target shell settings get secure enabled_accessibility_services 2>&1) -join '').Trim()
    $newAcc = Add-ToColonList $acc 'app.orchard.tv/app.orchard.tv.guard.HomeGuardService'
    & $AdbPath -s $Target shell "settings put secure enabled_accessibility_services '$newAcc'" 2>&1 | Out-Null
    & $AdbPath -s $Target shell settings put secure accessibility_enabled 1 2>&1 | Out-Null

    & $AdbPath -s $Target shell am broadcast -a app.orchard.tv.CONFIG -n app.orchard.tv/.guard.ConfigReceiver --ez keep_adb true 2>&1 | Out-Null
    & $AdbPath -s $Target shell am start -W -n app.orchard.tv/.MainActivity 2>&1 | Out-Null
    Write-Host "    Aerial 桌面与守护已启用并切回前台。" -ForegroundColor Green
}

function Keep-AdsDisabledAndClean {
    Write-Host "`n[3] 停用/强停无关广告与遥测插件，并清理广告缓存..." -ForegroundColor Cyan
    $sdkStr = ((& $AdbPath -s $Target shell getprop ro.build.version.sdk 2>&1) -join '').Trim()
    $sdk = 0; [int]::TryParse($sdkStr, [ref]$sdk) | Out-Null

    $disabledOk = 0
    foreach ($pkg in $AdAndBloatPackages) {
        if ($sdk -ge 24) {
            $res = (& $AdbPath -s $Target shell pm disable-user --user 0 $pkg 2>&1) -join ' '
            if ($res -match 'disabled') { $disabledOk++ }
        }
        & $AdbPath -s $Target shell am force-stop $pkg 2>&1 | Out-Null
    }
    if ($sdk -lt 24) {
        Write-Host "    [提示] 当前为 Android 6 (SDK $sdk)，系统限制非 root 执行 pm disable-user；已强停全部 $($AdAndBloatPackages.Count) 个广告/插件进程（建议配合路由器导入 output\ad_domains.txt 彻底拦截）。" -ForegroundColor Yellow
    } else {
        Write-Host "    已停用 $disabledOk / $($AdAndBloatPackages.Count) 个广告与无关插件。" -ForegroundColor Green
    }

    $cleanedCount = 0
    foreach ($d in $AdCacheDirs) {
        $exists = (& $AdbPath -s $Target shell "if [ -e '$d' ]; then echo EXISTS; fi" 2>&1) -join ''
        if ($exists -match 'EXISTS') {
            & $AdbPath -s $Target shell "rm -rf '$d'" 2>&1 | Out-Null
            Write-Host "    已清理缓存：$d" -ForegroundColor Gray
            $cleanedCount++
        }
    }
    Write-Host "    广告缓存清理完成（本次命中 $cleanedCount 个目录）。" -ForegroundColor Green
}

function Restore-EssentialNative {
    Write-Host "`n[4] 确保原生必要功能（桌面/应用商店/米家/小爱/投屏/HDMI）处于启用状态..." -ForegroundColor Cyan
    $sdkStr = ((& $AdbPath -s $Target shell getprop ro.build.version.sdk 2>&1) -join '').Trim()
    $sdk = 0; [int]::TryParse($sdkStr, [ref]$sdk) | Out-Null
    if ($sdk -ge 24) {
        foreach ($pkg in $EssentialNativePackages) {
            & $AdbPath -s $Target shell pm enable --user 0 $pkg 2>&1 | Out-Null
        }
    }
    & $AdbPath -s $Target shell input keyevent KEYCODE_HOME 2>&1 | Out-Null
    Write-Host "    已切回小米原生桌面（必要功能均正常保留）。" -ForegroundColor Green
}

function Invoke-PerformanceBoost {
    Write-Host "`n[加速] 关闭窗口/过渡动画、释放系统缓存、强停冗余后台并限制广告唤醒..." -ForegroundColor Cyan
    $adList = $AdAndBloatPackages -join ' '
    $idleList = 'com.xiaomi.mitv.mediaexplorer com.xiaomi.smarthome.tv.service com.xiaomi.mitv.appstore com.xiaodianshi.tv.yst com.ktcp.video com.cibn.tv'
    $sh = "settings put global window_animation_scale 0; settings put global transition_animation_scale 0; settings put global animator_duration_scale 0; pm trim-caches 2000M; for p in $adList; do appops set `$p WAKE_LOCK ignore 2>/dev/null; am force-stop `$p 2>/dev/null; done; for p in $idleList; do am force-stop `$p 2>/dev/null; done; am kill-all 2>/dev/null"
    & $AdbPath -s $Target shell $sh 2>&1 | Out-Null
    Keep-AdsDisabledAndClean
    $mem = (& $AdbPath -s $Target shell "cat /proc/meminfo | grep MemAvailable" 2>&1) -join ''
    Write-Host "    加速完成！当前可用内存：$($mem.Trim())" -ForegroundColor Green
}

function Invoke-FullRollback {
    Disable-AerialGuard
    Write-Host "`n[3] 还原全部系统组件..." -ForegroundColor Cyan
    $allPkgs = $EssentialNativePackages + $AdAndBloatPackages
    foreach ($pkg in $allPkgs) {
        & $AdbPath -s $Target shell pm enable --user 0 $pkg 2>&1 | Out-Null
    }
    & $AdbPath -s $Target shell input keyevent KEYCODE_HOME 2>&1 | Out-Null
    Write-Host "    全部组件已还原并切回小米原生桌面。" -ForegroundColor Green
}

# === 启动流程 ===
Write-Host "================================================================" -ForegroundColor Cyan
Write-Host "   SmartTV-Fresh-Toolkit | 小米电视去广告·桌面管理·流畅加速" -ForegroundColor Cyan
Write-Host "================================================================" -ForegroundColor Cyan

$ipInfo = Resolve-TvIp -TvIp $TvIp -WorkDir $WorkDir
$Target = $ipInfo.Target

if ($Mode -eq 'menu') {
    Write-Host "`n  目标设备：$Target" -ForegroundColor Gray
    Write-Host "  [1] 原生洁净模式（还原小米原生桌面+应用商店/米家/小爱，保持广告插件停用/强停+清缓存）"
    Write-Host "  [2] Aerial 无广告桌面模式（启用/修复 Aerial 桌面守护 + ADB 常开 + 清广告缓存）"
    Write-Host "  [3] 仅清理广告缓存与强停广告进程（不切换桌面）"
    Write-Host "  [4] 一键流畅加速（关动画 + 清系统缓存 + 强停后台驻留 + 禁广告唤醒）"
    Write-Host "  [5] 完全还原出厂状态（关闭 Aerial 守护 + 启用全部系统包）"
    Write-Host "  [0] 退出"
    $choice = Read-Host "`n请输入数字 [0-5]"
    switch ($choice) {
        '1' { $Mode = 'native-clean' }
        '2' { $Mode = 'aerial' }
        '3' { $Mode = 'clean-ads' }
        '4' { $Mode = 'boost' }
        '5' { $Mode = 'full-rollback' }
        default { Write-Host "已退出。"; exit 0 }
    }
}

Write-Host "`n[1] 正在连接电视 $Target ..." -ForegroundColor Cyan
$dev = Connect-TvAdb -Adb $AdbPath -Target $Target
if (-not $dev) { exit 1 }
Save-TvNetworkState -IpInfo $ipInfo

switch ($Mode) {
    'native-clean' {
        Disable-AerialGuard
        Keep-AdsDisabledAndClean
        Restore-EssentialNative
    }
    'aerial' {
        Enable-AerialGuard
        Keep-AdsDisabledAndClean
    }
    'clean-ads' {
        Keep-AdsDisabledAndClean
    }
    'boost' {
        Invoke-PerformanceBoost
    }
    'full-rollback' {
        Invoke-FullRollback
    }
}

Write-Host "`n[完成] 已自动断开 ADB 连接。" -ForegroundColor Gray
& $AdbPath disconnect 2>&1 | Out-Null
Write-Host "全部操作完成！" -ForegroundColor Green
