<#
.SYNOPSIS
    原生投屏组件一键回滚脚本（与 debloat_cast.ps1 100% 一一对应）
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

$RollbackCastPackages = @(
    'com.hpplay.happyplay.aw'  # 乐播投屏
)

$SuccessCount = 0
foreach ($pkg in $RollbackCastPackages) {
    Write-Host "[ENABLE] $pkg ..." -ForegroundColor Cyan
    & $AdbPath -s $Device shell appops set $pkg WAKE_LOCK default 2>&1 | Out-Null
    $res = (& $AdbPath -s $Device shell pm enable --user 0 $pkg 2>&1) -join ' '
    if ($res -match 'enabled') {
        Write-Host "  OK: $res" -ForegroundColor Green
        $SuccessCount++
    } else {
        Write-Host "  WARN/FAIL: $res" -ForegroundColor Yellow
    }
}

Write-Host "`nRollback done. Enabled: $SuccessCount / $($RollbackCastPackages.Count)" -ForegroundColor Green
& $AdbPath disconnect 2>&1 | Out-Null
