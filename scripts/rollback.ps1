<#
.SYNOPSIS
    小米电视一键回滚脚本（与 debloat.ps1 100% 一一对应）
.NOTES
    优先恢复原生桌面 com.mitv.tvhome，再逐一恢复其余已停用组件。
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

# 优先恢复原生桌面，确保随时可一键救回桌面
$RollbackPackages = @(
    'com.mitv.tvhome',                         # 小米原生桌面 (PatchWall)
    'com.miui.systemAdSolution',               # 系统广告引擎
    'com.miui.tv.analytics',                   # MIUI TV 行为统计
    'com.xiaomi.statistic',                    # 小米电视数据上报
    'com.xiaomi.tvqs',                         # 电视质量监控
    'com.xiaomi.mitv.tvpush.tvpushservice',    # 消息推送服务
    'com.mitv.cloudcontrol',                   # 云控中心
    'com.duokan.videodaily',                   # 今日头屏
    'com.mitv.screensaver',                    # 智能屏保
    'com.xiaomi.mibox.lockscreen',             # 画报/锁屏服务
    'com.mitv.shoplugin',                      # 商城购物插件
    'com.xiaomi.mitv.payment',                 # 小米电视支付组件
    'com.xiaomi.mitv.pay',                     # 小米电视支付底层组件
    'com.xiaomi.gamecenter.sdk.service.mibox', # 游戏中心 SDK 服务
    'com.xiaomi.mitv.tvmanager',               # 电视管家
    'cleantools.mitv.com.tvcleantools',        # 冗余清理工具
    'com.xiaomi.mitv.upgrade',                 # 系统更新服务
    'com.xiaomi.mitv.karaoke.service',         # K 歌插件服务
    'com.xm.webcontent',                       # 小米内置推广网页容器
    'com.xiaomi.smarthome.tv.service',         # 米家电视智能家居助手
    'com.xiaomi.mitv.appstore'                 # 小米应用商店
)

$SuccessCount = 0
foreach ($pkg in $RollbackPackages) {
    Write-Host "[ENABLE] $pkg ..." -ForegroundColor Cyan
    $res = (& $AdbPath -s $Device shell pm enable --user 0 $pkg 2>&1) -join ' '
    if ($res -match 'enabled') {
        Write-Host "  OK: $res" -ForegroundColor Green
        $SuccessCount++
    } else {
        Write-Host "  WARN/FAIL: $res" -ForegroundColor Yellow
    }
}

Write-Host "`nRollback done. Enabled: $SuccessCount / $($RollbackPackages.Count)" -ForegroundColor Green
& $AdbPath disconnect 2>&1 | Out-Null
