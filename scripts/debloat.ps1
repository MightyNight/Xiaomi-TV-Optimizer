<#
.SYNOPSIS
    小米电视 100% 可逆精简脚本（仅使用 pm disable-user --user 0，严禁卸载）
.NOTES
    红线：必须在第三方开源桌面（如 Aerial TV）安装并经遥控器实测可用后，才允许运行本脚本停用原生桌面 com.mitv.tvhome！
    回滚：运行同目录下的 .\rollback.ps1 即可一键恢复所有组件。
#>
param(
    [string]$TvIp = '',
    [string]$WorkDir = ''
)

$ErrorActionPreference = 'Continue'
if ([string]::IsNullOrWhiteSpace($WorkDir)) { $WorkDir = Split-Path -Parent $PSScriptRoot }
. (Join-Path $PSScriptRoot 'common-adb.ps1')

$AdbPath = Resolve-AdbPath -WorkDir $WorkDir
if (-not $AdbPath) { exit 1 }
$ipInfo = Resolve-TvIp -TvIp $TvIp -WorkDir $WorkDir
$Device = $ipInfo.Target
$dev = Connect-TvAdb -Adb $AdbPath -Target $Device
if (-not $dev) { exit 1 }
Save-TvNetworkState -IpInfo $ipInfo

# [必停-广告与遥测]
$AdAndTelemetryPackages = @(
    'com.miui.systemAdSolution',           # 系统广告引擎（核心）
    'com.miui.tv.analytics',               # MIUI TV 行为统计与广告追踪
    'com.xiaomi.statistic',                # 小米电视数据上报
    'com.xiaomi.tvqs',                     # 电视质量监控与崩溃日志上报
    'com.xiaomi.mitv.tvpush.tvpushservice',# 消息推送服务
    'com.mitv.cloudcontrol',               # 云控中心（静默配置与后台下载）
    'com.duokan.videodaily',               # 今日头屏
    'com.mitv.screensaver',                # 智能屏保（含屏保广告与埋点）
    'com.xiaomi.mibox.lockscreen'          # 画报/锁屏服务
)

# [建议停用-无关插件]
$OptionalBloatPackages = @(
    'com.mitv.shoplugin',                      # 商城购物插件
    'com.xiaomi.mitv.payment',                 # 小米电视支付组件
    'com.xiaomi.mitv.pay',                     # 小米电视支付底层组件
    'com.xiaomi.gamecenter.sdk.service.mibox', # 游戏中心 SDK 服务
    'com.xiaomi.mitv.tvmanager',               # 电视管家（含保活与清理弹窗）
    'cleantools.mitv.com.tvcleantools',        # 冗余清理工具
    'com.xiaomi.mitv.upgrade',                 # 系统更新服务（防止 OTA 弹窗与组件复活）
    'com.xiaomi.mitv.karaoke.service',         # K 歌插件服务
    'com.xm.webcontent',                       # 小米内置推广网页容器
    'com.xiaomi.smarthome.tv.service',         # 米家电视智能家居助手
    'com.xiaomi.mitv.appstore'                 # 小米应用商店
)

# [原生桌面 - 严格置于脚本末尾，仅在新桌面实机验证后停用]
$StockLauncherPackages = @(
    'com.mitv.tvhome'                          # 小米原生桌面 (PatchWall)
)

$AllTargets = $AdAndTelemetryPackages + $OptionalBloatPackages + $StockLauncherPackages
$SuccessCount = 0
$FailList = @()

foreach ($pkg in $AllTargets) {
    Write-Host "[DISABLE] $pkg ..." -ForegroundColor Cyan
    $res = (& $AdbPath -s $Device shell pm disable-user --user 0 $pkg 2>&1) -join ' '
    if ($res -match 'disabled-user|new state: disabled') {
        Write-Host "  OK: $res" -ForegroundColor Green
        $SuccessCount++
    } else {
        Write-Host "  WARN/FAIL: $res" -ForegroundColor Yellow
        $FailList += "$pkg ($res)"
    }
}

Write-Host "`nDone. Disabled: $SuccessCount / $($AllTargets.Count)" -ForegroundColor Green
if ($FailList.Count -gt 0) {
    Write-Host "Warnings/Failures (Android 6 非 root 可改用 tv-manage.ps1 的加速/强停+路由器拦截):" -ForegroundColor Yellow
    $FailList | ForEach-Object { Write-Host "  - $_" }
}
& $AdbPath disconnect 2>&1 | Out-Null
