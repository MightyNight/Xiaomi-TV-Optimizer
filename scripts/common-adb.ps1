<#
.SYNOPSIS
    Xiaomi-TV-Optimizer v2.0 公共 ADB、自动品牌 Profile 匹配与局域网电视连接模块
.DESCRIPTION
    1. Resolve-AdbPath: 优先查找本地 tools\platform-tools\adb.exe -> 系统 PATH -> 缺失时支持一键从 Google 官方下载解压
    2. Resolve-TvIp: 自动检测本机局域网段，首次运行或切换新网络时提醒输入电视 IP，同网段直接回车复用
    3. Connect-TvAdb: 统一执行 ADB 连接、未授权遥控器确认重试与设备型号/品牌/架构/SDK 读取
    4. Resolve-TvProfile: 按 priority 顺序自动匹配 profiles\*.json（小米优先，自动覆盖海信/TCL/创维与通用 Android TV 兜底）
    5. Get-InstalledPackageSet: 读取电视实际已安装包集合，确保只操作存在的包，绝不误伤白名单
#>

function Get-ToolkitRoot {
    return (Split-Path -Parent $PSScriptRoot)
}

function Resolve-AdbPath {
    param([string]$WorkDir = (Get-ToolkitRoot))

    $localAdb = Join-Path $WorkDir 'tools\platform-tools\adb.exe'
    if (Test-Path $localAdb) { return $localAdb }

    $sysAdb = Get-Command adb -ErrorAction SilentlyContinue
    if ($sysAdb) { return $sysAdb.Source }

    Write-Host "[提示] 未在本地 tools\platform-tools 或系统 PATH 中找到 ADB 工具。" -ForegroundColor Yellow
    $ans = (Read-Host "是否现在从 Google 官方自动下载便携版 Android Platform-Tools（约 6MB）？[Y/n]").Trim()
    if ($ans -eq '' -or $ans -match '^[Yy]') {
        $toolsDir = Join-Path $WorkDir 'tools'
        if (-not (Test-Path $toolsDir)) { New-Item -ItemType Directory -Path $toolsDir -Force | Out-Null }
        $zipPath = Join-Path $toolsDir 'platform-tools-latest-windows.zip'
        $dlUrl = 'https://dl.google.com/android/repository/platform-tools-latest-windows.zip'
        try {
            [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
            Write-Host "    正在下载：$dlUrl ..." -ForegroundColor Cyan
            Invoke-WebRequest -Uri $dlUrl -OutFile $zipPath -UseBasicParsing
            Write-Host "    正在解压至 $toolsDir ..." -ForegroundColor Cyan
            Expand-Archive -Path $zipPath -DestinationPath $toolsDir -Force
            Remove-Item -Path $zipPath -Force -ErrorAction SilentlyContinue
            if (Test-Path $localAdb) {
                Write-Host "    ADB 便携版已就绪：$localAdb" -ForegroundColor Green
                return $localAdb
            }
        } catch {
            Write-Host "    [错误] 自动下载 ADB 失败：$($_.Exception.Message)" -ForegroundColor Red
            Write-Host "    请手动下载 https://developer.android.com/tools/releases/platform-tools 并解压至 tools\platform-tools\" -ForegroundColor Yellow
        }
    }
    return $null
}

function Get-LocalSubnetInfo {
    $ipObj = Get-NetIPAddress -AddressFamily IPv4 -ErrorAction SilentlyContinue |
        Where-Object {
            $_.IPAddress -notlike '127.*' -and
            $_.IPAddress -notlike '169.254.*' -and
            $_.InterfaceAlias -notmatch 'Loopback|vEthernet|WSL|Hyper-V|VMware|VirtualBox|Bluetooth|Tailscale|Clash|Mihomo|Meta'
        } |
        Sort-Object InterfaceMetric |
        Select-Object -First 1
    if ($ipObj) {
        $parts = $ipObj.IPAddress -split '\.'
        return [PSCustomObject]@{
            PcIp   = $ipObj.IPAddress
            Subnet = "$($parts[0]).$($parts[1]).$($parts[2])"
        }
    }
    return [PSCustomObject]@{ PcIp = '未知'; Subnet = '' }
}

function Resolve-TvIp {
    param(
        [string]$TvIp = '',
        [string]$WorkDir = (Get-ToolkitRoot)
    )

    $netInfo = Get-LocalSubnetInfo
    $stateFile = Join-Path $WorkDir 'scripts\.last_tv_network.json'
    $savedIp = ''
    $savedSubnet = ''

    if (Test-Path $stateFile) {
        try {
            $st = Get-Content $stateFile -Raw -Encoding UTF8 | ConvertFrom-Json
            $savedIp = $st.TvIp
            $savedSubnet = $st.Subnet
        } catch {}
    }

    Write-Host "    当前电脑局域网 IP：$($netInfo.PcIp)" -ForegroundColor Gray

    if ([string]::IsNullOrWhiteSpace($TvIp)) {
        $isNewNetwork = [string]::IsNullOrWhiteSpace($savedIp) -or ($netInfo.Subnet -and $savedSubnet -and ($netInfo.Subnet -ne $savedSubnet))
        if ($isNewNetwork) {
            if ($savedSubnet -and $netInfo.Subnet -and ($netInfo.Subnet -ne $savedSubnet)) {
                Write-Host "    检测到您切换了新网络（上次网段 $savedSubnet.x -> 当前网段 $($netInfo.Subnet).x）！" -ForegroundColor Yellow
            } else {
                Write-Host "    首次运行，请查看智能电视「设置 -> 网络 -> 网络详情」中的 IPv4 地址。" -ForegroundColor Yellow
            }
            $hint = if ($netInfo.Subnet) { "（例如 $($netInfo.Subnet).105）" } else { "（例如 192.168.1.105）" }
            while ([string]::IsNullOrWhiteSpace($TvIp)) {
                $TvIp = (Read-Host "    请输入当前网络下智能电视的 IP 地址 $hint").Trim()
            }
        } else {
            $inputIp = (Read-Host "    请输入电视 IP 地址（直接回车沿用上次：$savedIp）").Trim()
            $TvIp = if ([string]::IsNullOrWhiteSpace($inputIp)) { $savedIp } else { $inputIp }
        }
    }

    $TvIp = ($TvIp -replace ':\d+$', '').Trim()

    return [PSCustomObject]@{
        TvIp      = $TvIp
        Target    = "${TvIp}:5555"
        Subnet    = $netInfo.Subnet
        StateFile = $stateFile
    }
}

function Save-TvNetworkState {
    param($IpInfo)
    try {
        @{ TvIp = $IpInfo.TvIp; Subnet = $IpInfo.Subnet } | ConvertTo-Json | Out-File -FilePath $IpInfo.StateFile -Encoding utf8
    } catch {}
}

function Connect-TvAdb {
    param(
        [string]$Adb,
        [string]$Target
    )

    $connected = $false
    for ($try = 1; $try -le 2; $try++) {
        & $Adb disconnect 2>&1 | Out-Null
        & $Adb connect $Target 2>&1 | Out-Null
        Start-Sleep -Seconds 2
        $devOut = (& $Adb devices 2>&1) -join "`n"
        if ($devOut -match [regex]::Escape($Target) + '\s+device') {
            $connected = $true
            break
        }
        if ($devOut -match 'unauthorized') {
            Write-Host "    [等待授权] 电视屏幕已弹出「允许 USB/网络调试吗？」，请用遥控器勾选「一律允许」并点确定！" -ForegroundColor Yellow
            Read-Host "    在电视上点确定后，按回车继续"
        } else {
            Write-Host "    [连接失败] 无法连接 $Target。请确认电视已开机、与电脑同一 Wi-Fi 且已开启「ADB 调试」。" -ForegroundColor Red
            return $null
        }
    }
    if (-not $connected) {
        Write-Host "    [失败] ADB 未获得授权或连接超时，已中止。" -ForegroundColor Red
        return $null
    }

    $model = ((& $Adb -s $Target shell getprop ro.product.model 2>&1) -join '').Trim()
    $manufacturer = ((& $Adb -s $Target shell getprop ro.product.manufacturer 2>&1) -join '').Trim()
    $brand = ((& $Adb -s $Target shell getprop ro.product.brand 2>&1) -join '').Trim()
    $abi = ((& $Adb -s $Target shell getprop ro.product.cpu.abi 2>&1) -join '').Trim()
    $sdkStr = ((& $Adb -s $Target shell getprop ro.build.version.sdk 2>&1) -join '').Trim()
    $sdk = 0; [int]::TryParse($sdkStr, [ref]$sdk) | Out-Null
    $platform = ((& $Adb -s $Target shell getprop ro.board.platform 2>&1) -join '').Trim()
    $hardware = ((& $Adb -s $Target shell getprop ro.hardware 2>&1) -join '').Trim()
    $memKbStr = ((& $Adb -s $Target shell "grep MemTotal /proc/meminfo" 2>&1) -join '').Trim()
    $memMb = 0
    if ($memKbStr -match '(\d+)') {
        $memMb = [int][Math]::Round([double]$Matches[1] / 1024)
    }
    $isAmlogic = ($platform -match 'amlogic|meson|s905|t972|t982' -or $hardware -match 'amlogic|meson')
    $tier = if ($memMb -gt 0 -and $memMb -le 1536 -or $sdk -le 23) { 'low' } elseif ($memMb -ge 2560 -and $sdk -ge 28) { 'high' } else { 'mid' }

    Write-Host "    已连接：$model | 品牌：$manufacturer/$brand | 架构：$abi | SDK $sdk | 内存：${memMb}MB | 平台：$platform ($tier 档)" -ForegroundColor Green
    return [PSCustomObject]@{
        Model        = $model
        Manufacturer = $manufacturer
        Brand        = $brand
        Abi          = $abi
        Sdk          = $sdk
        Platform     = $platform
        Hardware     = $hardware
        MemTotalMb   = $memMb
        IsAmlogic    = $isAmlogic
        Tier         = $tier
    }
}

function Get-InstalledAppVersion {
    param(
        [string]$Adb,
        [string]$Target,
        [string]$PackageName
    )
    $pathOut = ((& $Adb -s $Target shell pm path $PackageName 2>&1) -join '').Trim()
    if ($pathOut -notmatch 'package:') { return $null }
    $dump = (& $Adb -s $Target shell "dumpsys package $PackageName | grep versionName" 2>&1) -join "`n"
    if ($dump -match 'versionName=([^\s]+)') {
        return $Matches[1].Trim()
    }
    return ''
}

function Normalize-VersionTokens {
    param([string]$Ver)
    if ([string]::IsNullOrWhiteSpace($Ver)) { return @() }
    $clean = $Ver.Trim() -replace '^[vV]', '' -replace '[a-zA-Z]+$', '' -replace '^[^0-9]+', ''
    $parts = [regex]::Matches($clean, '\d+') | ForEach-Object { [int64]$_.Value }
    return @($parts)
}

function Test-IsRemoteVersionNewer {
    param(
        [string]$InstalledVer,
        [string]$RemoteTag
    )
    if ([string]::IsNullOrWhiteSpace($RemoteTag)) { return $false }
    if ([string]::IsNullOrWhiteSpace($InstalledVer)) { return $true }
    $a = Normalize-VersionTokens $InstalledVer
    $b = Normalize-VersionTokens $RemoteTag
    if ($a.Count -eq 0 -or $b.Count -eq 0) {
        return ($InstalledVer.Trim().ToLower() -ne ($RemoteTag.Trim() -replace '^[vV]', '').ToLower())
    }
    $len = [Math]::Max($a.Count, $b.Count)
    for ($i = 0; $i -lt $len; $i++) {
        $av = if ($i -lt $a.Count) { $a[$i] } else { 0 }
        $bv = if ($i -lt $b.Count) { $b[$i] } else { 0 }
        if ($bv -gt $av) { return $true }
        if ($bv -lt $av) { return $false }
    }
    return $false
}

function Resolve-TvProfile {
    param(
        $DeviceInfo,
        [string]$WorkDir = (Get-ToolkitRoot),
        [string]$ForceProfile = ''
    )

    $profilesDir = Join-Path $WorkDir 'profiles'
    $allProfiles = @()
    if (Test-Path $profilesDir) {
        Get-ChildItem -Path $profilesDir -Filter '*.json' | ForEach-Object {
            try {
                $obj = Get-Content $_.FullName -Raw -Encoding UTF8 | ConvertFrom-Json
                $allProfiles += $obj
            } catch {}
        }
    }
    $allProfiles = $allProfiles | Sort-Object { if ($_.priority) { [int]$_.priority } else { 50 } }

    if (-not [string]::IsNullOrWhiteSpace($ForceProfile)) {
        $forced = $allProfiles | Where-Object { $_.id -eq $ForceProfile } | Select-Object -First 1
        if ($forced) { return $forced }
    }

    $mfr = ($DeviceInfo.Manufacturer + '').ToLower()
    $brd = ($DeviceInfo.Brand + '').ToLower()
    $mdl = ($DeviceInfo.Model + '').ToLower()

    foreach ($p in $allProfiles) {
        if ($p.id -eq 'generic') { continue }
        $hitMfr = $p.matchManufacturers | Where-Object { $_ -and $mfr.Contains($_.ToLower()) }
        $hitBrd = $p.matchBrands | Where-Object { $_ -and $brd.Contains($_.ToLower()) }
        $hitMdl = $p.matchModelPrefixes | Where-Object { $_ -and $mdl.StartsWith($_.ToLower()) }
        if ($hitMfr -or $hitBrd -or $hitMdl) {
            return $p
        }
    }

    $generic = $allProfiles | Where-Object { $_.id -eq 'generic' } | Select-Object -First 1
    if ($generic) { return $generic }

    return [PSCustomObject]@{
        id                     = 'generic'
        displayName            = '通用 Android TV'
        stockLaunchers         = @()
        essentialWhitelist     = @()
        adAndTelemetryPackages = @()
        optionalBloatPackages  = @('com.hpplay.happyplay.aw')
        idleBackgroundPackages = @()
        adCacheDirs            = @('/sdcard/ad', '/sdcard/miad')
    }
}

function Get-InstalledPackageSet {
    param(
        [string]$Adb,
        [string]$Target
    )
    $set = New-Object 'System.Collections.Generic.HashSet[string]'
    $raw = & $Adb -s $Target shell pm list packages 2>&1
    foreach ($line in $raw) {
        $s = ($line + '').Trim()
        if ($s -match '^package:(.+)$') {
            [void]$set.Add($Matches[1].Trim())
        }
    }
    return $set
}

function Test-IsProtectedSystemPackage {
    param(
        [string]$Pkg,
        [string[]]$Whitelist = @()
    )
    if ($Whitelist -contains $Pkg) { return $true }
    # 跨品牌硬性防变砖关键词：严禁停用系统UI、设置、HDMI信号源、蓝牙/遥控器、网络核心
    if ($Pkg -match 'systemui|\.settings$|tvinput|hdmi|bluetooth|remotecontroller|wifi|networkstack') {
        return $true
    }
    return $false
}
