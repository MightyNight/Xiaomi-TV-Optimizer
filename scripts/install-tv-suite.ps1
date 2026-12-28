<#
.SYNOPSIS
    智能电视开源无广告全家桶一键安装/自动更新脚本（自动抓取 GitHub 最新 Release）
.DESCRIPTION
    已移除 FongMi/TV；统一按电视 CPU 架构 (32/64 位)、Android SDK 与内存分档部署/更新至最新版：
      1. Aerial TV（pengchujin/aerial-tv）：极简无广告桌面
      2. LiteCast（Jaqennn/LiteCast）：无广告 AirPlay / DLNA 投屏接收端（自动加电池白名单）
      3. mytv-android（mytv-android/mytv-android）：纯直播端（SDK 23+）
      4. TVBoxOSC（j4Uq/TVBoxOSC）：轻量点播/综合端（自动按 ABI 选 java32 / java64，支持自定义接口地址推送）
      5. SmartTube（yuliskov/SmartTube）：免 GMS YouTube TV 客户端（禁用崩溃 Receiver + 地区/SponsorBlock 优化指引）
      6. FlClash（chen08209/FlClash，可选，SDK 24+）：轻量 Clash/Mihomo 代理端，支持交互索要订阅并引导仅代理 SmartTube
      7. TvCleaner / MytvLiveUpdater（本仓库）：全品牌通用免 Root 清理与 IPv6 优先直播源更新工具
#>
param(
    [string]$Adb,
    [string]$Target,
    $DeviceInfo,
    [string]$WorkDir = '',
    [string]$TvboxApiUrl = '',
    [string]$FlClashSubUrl = '',
    [switch]$SkipVpn,
    [switch]$SkipAppUpdate
)

$ErrorActionPreference = 'Continue'
if ([string]::IsNullOrWhiteSpace($WorkDir)) { $WorkDir = Split-Path -Parent $PSScriptRoot }
$ApksDir = Join-Path $WorkDir 'apks'
if (-not (Test-Path $ApksDir)) { New-Item -ItemType Directory -Path $ApksDir -Force | Out-Null }

# 确保公共版本对比函数可用（兼容单独调用此脚本）
if (-not (Get-Command Get-InstalledAppVersion -ErrorAction SilentlyContinue)) {
    . (Join-Path $PSScriptRoot 'common-adb.ps1')
}

function Install-GitHubApk {
    param(
        [string]$Name,
        [string]$PackageName,
        [string]$LocalFilter,
        [string]$Repo,
        [string]$AssetRegex,
        [string]$FallbackRegex = ''
    )

    $installedVer = Get-InstalledAppVersion -Adb $Adb -Target $Target -PackageName $PackageName
    $remoteRel = $null
    $needInstall = ($null -eq $installedVer)

    [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
    if (-not $SkipAppUpdate) {
        try {
            $remoteRel = Invoke-RestMethod -Uri "https://api.github.com/repos/$Repo/releases/latest" `
                -Headers @{ 'User-Agent' = 'Xiaomi-TV-Optimizer' } -TimeoutSec 18
        } catch {
            Write-Host "    [提示] 查询 $Repo 最新版失败（将回退本地缓存或保留已装版本）：$($_.Exception.Message)" -ForegroundColor Yellow
        }
    }

    if ($null -ne $installedVer) {
        if ($remoteRel -and (Test-IsRemoteVersionNewer -InstalledVer $installedVer -RemoteTag $remoteRel.tag_name)) {
            Write-Host "    [发现新版] $Name：$installedVer -> $($remoteRel.tag_name)，准备覆盖更新..." -ForegroundColor Yellow
            $needInstall = $true
        } else {
            Write-Host "    [已最新] $Name ($installedVer)" -ForegroundColor Green
            return $true
        }
    }

    $apkFile = $null
    if ($needInstall -and $remoteRel) {
        $asset = $remoteRel.assets | Where-Object { $_.name -match $AssetRegex } | Select-Object -First 1
        if (-not $asset -and $FallbackRegex) {
            $asset = $remoteRel.assets | Where-Object { $_.name -match $FallbackRegex } | Select-Object -First 1
        }
        if ($asset) {
            $candidate = Join-Path $ApksDir $asset.name
            if (-not (Test-Path $candidate) -or ((Get-Item $candidate).Length -ne $asset.size)) {
                Write-Host "    [在线下载] $Name $($remoteRel.tag_name) -> $($asset.name) ($([Math]::Round($asset.size/1MB,1)) MB)..." -ForegroundColor Cyan
                try {
                    Invoke-WebRequest -Uri $asset.browser_download_url -OutFile $candidate -UseBasicParsing
                } catch {
                    Write-Host "    [警告] 下载失败，尝试回退本地缓存：$($_.Exception.Message)" -ForegroundColor Yellow
                }
            } else {
                Write-Host "    [缓存命中] $($asset.name)（已是最新 Release）" -ForegroundColor Green
            }
            if (Test-Path $candidate) { $apkFile = $candidate }
        } else {
            Write-Host "    [警告] $Repo 最新 Release 未匹配到 $AssetRegex" -ForegroundColor Yellow
        }
    }

    if (-not $apkFile -and $LocalFilter) {
        $hit = Get-ChildItem -Path $ApksDir -Filter $LocalFilter -ErrorAction SilentlyContinue |
            Sort-Object LastWriteTime -Descending | Select-Object -First 1
        if ($hit) {
            $apkFile = $hit.FullName
            Write-Host "    [本地回退] $Name -> $($hit.Name)" -ForegroundColor Green
        }
    }

    if (-not $apkFile) {
        Write-Host "    [跳过] 未能获取 $Name 安装包。手动下载地址：https://github.com/$Repo/releases" -ForegroundColor Yellow
        return $false
    }

    Write-Host "    [安装中] 正在安装/更新 $Name ..." -ForegroundColor Cyan
    $out = (& $Adb -s $Target install -r $apkFile 2>&1) -join "`n"
    if ($out -match 'Success') {
        Write-Host "    [成功] $Name 安装/更新完成！" -ForegroundColor Green
        return $true
    } else {
        Write-Host "    [失败] $Name 安装失败：$out" -ForegroundColor Yellow
        return $false
    }
}

function Grant-BackgroundKeepAlive {
    param([string]$Pkg)
    & $Adb -s $Target shell dumpsys deviceidle whitelist +$Pkg 2>&1 | Out-Null
    & $Adb -s $Target shell appops set $Pkg RUN_IN_BACKGROUND allow 2>&1 | Out-Null
    & $Adb -s $Target shell appops set $Pkg RUN_ANY_IN_BACKGROUND allow 2>&1 | Out-Null
}

function Configure-TvboxHintsAndOptionalApi {
    param([string]$TvIpOnly)
    & $Adb -s $Target shell pm grant com.github.tvbox.osc.jun android.permission.READ_EXTERNAL_STORAGE 2>&1 | Out-Null
    & $Adb -s $Target shell pm grant com.github.tvbox.osc.jun android.permission.WRITE_EXTERNAL_STORAGE 2>&1 | Out-Null

    if ([string]::IsNullOrWhiteSpace($TvboxApiUrl)) {
        $ans = (Read-Host "`n    [TVBox 可选] 如需自动推送你的自定义点播配置地址（支持 http(s):// 或 clan://localhost/），请粘贴并回车（直接回车跳过）").Trim()
        $TvboxApiUrl = $ans
    }

    if (-not [string]::IsNullOrWhiteSpace($TvboxApiUrl)) {
        & $Adb -s $Target shell am start -W -n com.github.tvbox.osc.jun/com.github.tvbox.osc.ui.activity.HomeActivity 2>&1 | Out-Null
        Start-Sleep -Seconds 3
        $pushed = $false
        $encoded = [System.Uri]::EscapeDataString($TvboxApiUrl)
        foreach ($port in @(9978, 9979)) {
            try {
                $resp = Invoke-WebRequest -Uri "http://${TvIpOnly}:${port}/action" -Method POST `
                    -Body "do=api&url=$encoded" -ContentType 'application/x-www-form-urlencoded' `
                    -TimeoutSec 5 -UseBasicParsing
                if ($resp.StatusCode -ge 200 -and $resp.StatusCode -lt 300) {
                    Write-Host "    [TVBox] 已通过端口 :$port 推送自定义点播配置地址！" -ForegroundColor Green
                    $pushed = $true
                    break
                }
            } catch {}
        }
        if (-not $pushed) {
            Write-Host "    [TVBox] 未连通 :9978/:9979 局域网接口，请在电视打开 TVBox -> 设置 -> 配置地址 后访问 http://${TvIpOnly}:9978/ 粘贴。" -ForegroundColor Yellow
        }
    }

    Write-Host "`n    [TVBox 最佳画质与流畅预设建议（$($DeviceInfo.Tier) 档 / $($DeviceInfo.MemTotalMb)MB / $($DeviceInfo.Platform)）]" -ForegroundColor Cyan
    if ($DeviceInfo.IsAmlogic) {
        Write-Host "      - 播放器：EXO播放器 + 硬解码 + 渲染方式：TextureView（防 Amlogic 黑屏）" -ForegroundColor Gray
    } else {
        Write-Host "      - 播放器：EXO播放器 + 硬解码 + 渲染方式：SurfaceView（省 30-50MB 显存、高码率更稳）" -ForegroundColor Gray
    }
    Write-Host "      - 窗口预览：关闭（防低内存 OOM） | 弹幕：关闭（保帧率） | 去广告/聚合搜索/历史合并/自动换线：开启" -ForegroundColor Gray
}

function Configure-SmartTube {
    Grant-BackgroundKeepAlive -Pkg 'org.smarttube.stable'
    # 精简版/国产 TV ROM 上 UpdateChannelsReceiver 易触发 NPE 后台崩溃（Android 7+ 可逆停用）
    if ($DeviceInfo.Sdk -ge 24) {
        & $Adb -s $Target shell pm disable-user --user 0 org.smarttube.stable/com.liskovsoft.leanbackassistant.channels.UpdateChannelsReceiver 2>&1 | Out-Null
    }
    # 若本地 apks\SmartTubeBackup\ 存在预制备份则自动推送到 /sdcard/SmartTubeBackup/
    $localBackupDir = Join-Path $ApksDir 'SmartTubeBackup'
    if (Test-Path $localBackupDir) {
        & $Adb -s $Target shell mkdir -p /sdcard/SmartTubeBackup 2>&1 | Out-Null
        & $Adb -s $Target push "$localBackupDir\." /sdcard/SmartTubeBackup/ 2>&1 | Out-Null
        Write-Host "    [SmartTube] 已推送备份目录至 /sdcard/SmartTubeBackup/，请在 SmartTube「设置 -> 备份与恢复」中一键还原。" -ForegroundColor Green
    }
    Write-Host "`n    [SmartTube 首次优化清单（非 Root 系统禁止 ADB 直写应用私有 prefs，请在 App 内 10 秒勾选）]" -ForegroundColor Cyan
    Write-Host "      1. 首页显示国家/地区：设置 -> 常规 -> 地区/国家（选择你偏好的首页推荐区域，如 中国香港 / 台湾 / 日本 / 美国）" -ForegroundColor Gray
    Write-Host "      2. 默认开启 SponsorBlock：设置 -> SponsorBlock -> 开启（勾选跳过赞助广告/片头/片尾/订阅提醒）" -ForegroundColor Gray
    Write-Host "      3. 流畅画质优化：设置 -> 视频播放器 -> 缓冲设为中/高、启用硬解；低内存电视(<=1.5GB)建议上限 1080p60、关闭动画缩略图" -ForegroundColor Gray
}

function Configure-FlClash {
    param([string]$TvIpOnly)
    if ($DeviceInfo.Sdk -lt 24) {
        Write-Host "`n    [FlClash 提示] 当前电视为 Android SDK $($DeviceInfo.Sdk)（FlClash 要求 Android 7.0+ / SDK >= 24）。" -ForegroundColor Yellow
        Write-Host "                   老电视建议改用 sing-box SFA (legacy-android-5) 或在 Wi-Fi 中配置局域网 HTTP 代理。" -ForegroundColor Gray
        return
    }

    $flArch = if ($DeviceInfo.Abi -match 'arm64') { 'arm64' } else { 'armv7' }
    $flOk = Install-GitHubApk -Name "FlClash 轻量代理 ($flArch)" -PackageName 'com.follow.clash' `
        -LocalFilter "FlClash*android-$flArch*.apk" -Repo 'chen08209/FlClash' `
        -AssetRegex "android-$flArch\.apk$"
    if (-not $flOk) { return }

    Grant-BackgroundKeepAlive -Pkg 'com.follow.clash'

    if ([string]::IsNullOrWhiteSpace($FlClashSubUrl)) {
        Write-Host "`n    [FlClash 订阅配置] 输入的订阅链接仅在本次通过 Deep Link 推送到电视，绝不会写入仓库或日志。" -ForegroundColor Cyan
        $FlClashSubUrl = (Read-Host "    请粘贴你的 Clash/Mihomo 订阅地址（直接回车跳过，稍后自行导入）").Trim()
    }

    if (-not [string]::IsNullOrWhiteSpace($FlClashSubUrl)) {
        $encodedSub = [System.Uri]::EscapeDataString($FlClashSubUrl)
        $deepLink = "flclash://install-config?url=$encodedSub"
        & $Adb -s $Target shell am start -a android.intent.action.VIEW -d "'$deepLink'" com.follow.clash 2>&1 | Out-Null
        Write-Host "    [FlClash] 已拉起电视端订阅导入界面，请用遥控器确认保存并启用配置。" -ForegroundColor Green
    } else {
        & $Adb -s $Target shell am start -W -n com.follow.clash/.MainActivity 2>&1 | Out-Null
        Write-Host "    [FlClash] 已跳过自动导入订阅，已为你启动 FlClash 主界面。" -ForegroundColor Gray
    }

    Write-Host "`n    [FlClash 仅代理 SmartTube 2 步完成]" -ForegroundColor Cyan
    Write-Host "      1. 设置 -> 访问控制（分应用代理）-> 开启并选择「仅允许选中应用 / 白名单」-> 只勾选 SmartTube (org.smarttube.stable)" -ForegroundColor Gray
    Write-Host "      2. 返回主页点击启动按钮并在系统弹窗确认「允许创建 VPN 连接」（直播 MYTV 与 TVBox 将全部直连不走代理）" -ForegroundColor Gray
}

$isArm64 = ($DeviceInfo.Abi -match 'arm64')
$tvIpOnly = ($Target -replace ':\d+$', '').Trim()
$tvboxArch = if ($isArm64) { 'java64' } else { 'java32' }
$mytvArch = if ($isArm64) { 'arm64-v8a' } else { 'armeabi-v7a' }
$stArch = if ($isArm64) { 'arm64-v8a' } else { 'armeabi-v7a' }

Write-Host "`n[全家桶] 正在按架构 ($($DeviceInfo.Abi) / SDK $($DeviceInfo.Sdk) / $($DeviceInfo.MemTotalMb)MB / $($DeviceInfo.Tier) 档) 安装或更新至最新 GitHub Release..." -ForegroundColor Cyan

# 1. Aerial TV 无广告桌面
Install-GitHubApk -Name 'Aerial TV 无广告桌面' -PackageName 'app.orchard.tv' `
    -LocalFilter 'aerial*.apk' -Repo 'pengchujin/aerial-tv' -AssetRegex 'aerial-standard\.apk$' | Out-Null

# 2. LiteCast 无广告投屏接收端
$liteOk = Install-GitHubApk -Name 'LiteCast 无广告投屏' -PackageName 'io.github.litecast' `
    -LocalFilter 'LiteCast*.apk' -Repo 'Jaqennn/LiteCast' -AssetRegex 'LiteCast.*\.apk$'
if ($liteOk) {
    Grant-BackgroundKeepAlive -Pkg 'io.github.litecast'
}

# 3. mytv-android 纯直播端（Android 6.0+ / SDK >= 23）
if ($DeviceInfo.Sdk -ge 23) {
    Install-GitHubApk -Name "mytv-android 直播 ($mytvArch)" -PackageName 'com.github.mytv.android' `
        -LocalFilter "mytv-android-tv-*$mytvArch*original.apk" -Repo 'mytv-android/mytv-android' `
        -AssetRegex "$mytvArch.*original\.apk$" -FallbackRegex 'all.*original\.apk$' | Out-Null
} else {
    Write-Host "    [跳过] mytv-android 要求 Android 6.0+ (SDK >= 23)，当前 SDK $($DeviceInfo.Sdk)。" -ForegroundColor Yellow
}

# 4. TVBoxOSC 轻量综合影视端（已移除 FongMi/TV，全 Android 版本兼容）
$tvboxOk = Install-GitHubApk -Name "TVBoxOSC ($tvboxArch)" -PackageName 'com.github.tvbox.osc.jun' `
    -LocalFilter "TVBox*$tvboxArch*.apk" -Repo 'j4Uq/TVBoxOSC' `
    -AssetRegex "$tvboxArch\.apk$" -FallbackRegex 'java\.apk$'
if ($tvboxOk) {
    Configure-TvboxHintsAndOptionalApi -TvIpOnly $tvIpOnly
}

# 5. SmartTube（免 GMS YouTube TV 客户端）
$stOk = Install-GitHubApk -Name "SmartTube ($stArch)" -PackageName 'org.smarttube.stable' `
    -LocalFilter "SmartTube*$stArch*.apk" -Repo 'yuliskov/SmartTube' `
    -AssetRegex "stable.*$stArch\.apk$" -FallbackRegex "$stArch\.apk$"
if ($stOk) {
    Configure-SmartTube
}

# 6. FlClash VPN（可选，仅代理 SmartTube）
if (-not $SkipVpn) {
    if (-not [string]::IsNullOrWhiteSpace($FlClashSubUrl)) {
        Configure-FlClash -TvIpOnly $tvIpOnly
    } else {
        $vpnAns = (Read-Host "`n    [可选 VPN] 是否安装/更新 FlClash 并配置仅代理 SmartTube？[Y/n]").Trim()
        if ($vpnAns -eq '' -or $vpnAns -match '^[Yy]') {
            Configure-FlClash -TvIpOnly $tvIpOnly
        }
    }
}

# 7. 通用免 Root 电视小工具（一键清理 + MYTV IPv6 优先双栈直播源自动刷新，Android 5.0+）
Install-GitHubApk -Name '一键清理 (通用免 Root)' -PackageName 'com.tvoptimizer.cleaner' `
    -LocalFilter 'TvCleaner.apk' -Repo 'MightyNight/Xiaomi-TV-Optimizer' -AssetRegex '^TvCleaner\.apk$' | Out-Null

$updOk = Install-GitHubApk -Name '更新直播源 (MYTV 双栈 IPv6 优先)' -PackageName 'com.tvoptimizer.mytvupdater' `
    -LocalFilter 'MytvLiveUpdater.apk' -Repo 'MightyNight/Xiaomi-TV-Optimizer' -AssetRegex '^MytvLiveUpdater\.apk$'
if ($updOk) {
    & $Adb -s $Target shell pm grant com.tvoptimizer.mytvupdater android.permission.READ_EXTERNAL_STORAGE 2>&1 | Out-Null
    & $Adb -s $Target shell pm grant com.tvoptimizer.mytvupdater android.permission.WRITE_EXTERNAL_STORAGE 2>&1 | Out-Null
}

Write-Host "    [提示] 直播源测速与 mytv-android 硬件调优请运行 Update-Live-TV.bat 一键完成（仅配 MYTV，IPv6 优先）！" -ForegroundColor Cyan
