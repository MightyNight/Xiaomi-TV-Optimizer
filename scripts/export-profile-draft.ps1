<#
.SYNOPSIS
    社区共建工具：脱敏导出任意品牌智能电视的系统包清单草案（用于贡献 profiles\<brand>.json）
.DESCRIPTION
    仅读取 ro.product.manufacturer / brand / sdk 与第三方/系统包名，绝不导出序列号、MAC、IP 或个人账号信息。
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
$Target = $ipInfo.Target
$dev = Connect-TvAdb -Adb $AdbPath -Target $Target
if (-not $dev) { exit 1 }

$pkgs = @(& $AdbPath -s $Target shell pm list packages 2>&1 | ForEach-Object { ($_ + '').Trim() -replace '^package:', '' } | Where-Object { $_ } | Sort-Object)
$adHints = @($pkgs | Where-Object { $_ -match 'ad|adv|push|analytics|stat|screensaver|shop|mall|game|ota|upgrade|hpplay' })

$safeBrand = (($dev.Brand + '').ToLower() -replace '[^a-z0-9_-]', '')
if (-not $safeBrand) { $safeBrand = 'custom-tv' }
$outFile = Join-Path $WorkDir "output\profile_draft_${safeBrand}.json"

$draft = [ordered]@{
    id                     = $safeBrand
    displayName            = "$($dev.Manufacturer) / $($dev.Brand) 智能电视 (SDK $($dev.Sdk))"
    priority               = 10
    matchManufacturers     = @($dev.Manufacturer.ToLower())
    matchBrands            = @($dev.Brand.ToLower())
    matchModelPrefixes     = @()
    notes                  = "自动脱敏导出的品牌规则草案，请人工核对后提交 PR 至 profiles/${safeBrand}.json"
    suspectedAdOrBloatPkgs = $adHints
    totalInstalledPackages = $pkgs.Count
}

$draft | ConvertTo-Json -Depth 4 | Out-File -FilePath $outFile -Encoding utf8
& $AdbPath disconnect 2>&1 | Out-Null

Write-Host "`n[完成] 已导出脱敏品牌草案：$outFile" -ForegroundColor Green
Write-Host "       共扫描 $($pkgs.Count) 个包，自动筛出 $($adHints.Count) 个疑似广告/推送/冗余包。" -ForegroundColor Gray
