<#
.SYNOPSIS
    原生冗余投屏（乐播广告组件）100% 可逆停用脚本
.NOTES
    保留小米系统原生投屏/互联/无线投屏组件，仅停用乐播广告组件 com.hpplay.happyplay.aw。
    红线：仅使用 pm disable-user --user 0，严禁卸载。
    回滚：运行同目录下的 .\rollback_cast.ps1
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

$CastBloatPackages = @(
    'com.hpplay.happyplay.aw'  # 乐播投屏（广告与后台驻留）
)

$SuccessCount = 0
foreach ($pkg in $CastBloatPackages) {
    Write-Host "[DISABLE] $pkg ..." -ForegroundColor Cyan
    $res = (& $AdbPath -s $Device shell pm disable-user --user 0 $pkg 2>&1) -join ' '
    if ($res -match 'disabled-user|new state: disabled') {
        Write-Host "  OK: $res" -ForegroundColor Green
        $SuccessCount++
    } else {
        Write-Host "  WARN/FAIL: $res" -ForegroundColor Yellow
        & $AdbPath -s $Device shell appops set $pkg WAKE_LOCK ignore 2>&1 | Out-Null
        & $AdbPath -s $Device shell am force-stop $pkg 2>&1 | Out-Null
        Write-Host "  FALLBACK: 已设置 WAKE_LOCK ignore 并强停 $pkg（未卸载）" -ForegroundColor DarkYellow
    }
}

Write-Host "`nDone. Disabled: $SuccessCount / $($CastBloatPackages.Count)" -ForegroundColor Green
& $AdbPath disconnect 2>&1 | Out-Null
