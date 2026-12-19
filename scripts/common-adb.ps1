<#
.SYNOPSIS
    SmartTV-Fresh-Toolkit 公共 ADB 与局域网电视连接模块
.DESCRIPTION
    1. Resolve-AdbPath: 优先查找本地 tools\platform-tools\adb.exe -> 系统 PATH -> 缺失时支持一键从 Google 官方下载解压
    2. Resolve-TvIp: 自动检测本机局域网段，首次运行或切换新网络时提醒输入电视 IP，同网段直接回车复用
    3. Connect-TvAdb: 统一执行 ADB 连接、未授权遥控器确认重试与设备信息读取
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

    # 去掉用户可能顺手输入的 :5555 端口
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
    $abi = ((& $Adb -s $Target shell getprop ro.product.cpu.abi 2>&1) -join '').Trim()
    $sdk = ((& $Adb -s $Target shell getprop ro.build.version.sdk 2>&1) -join '').Trim()

    Write-Host "    已连接：$model | 架构：$abi | Android SDK $sdk" -ForegroundColor Green
    return [PSCustomObject]@{
        Model = $model
        Abi   = $abi
        Sdk   = $sdk
    }
}
