**中文** | [English](README.en.md)

# Xiaomi-TV-Optimizer | 小米智能电视去广告提速与老人直播一键优化工具

[![License: MIT](https://img.shields.io/badge/License-MIT-green.svg)](LICENSE)
[![Latest Release](https://img.shields.io/github/v/release/MightyNight/Xiaomi-TV-Optimizer)](https://github.com/MightyNight/Xiaomi-TV-Optimizer/releases/latest)
[![Platform](https://img.shields.io/badge/Platform-Windows%20%7C%20Android%20TV-blue.svg)](#前置要求)

> 一套**小米/红米智能电视优先深度适配、同时全面兼容海信/Vidda、TCL/雷鸟、创维/酷开及通用 Android TV** 的 100% 可逆去广告、流畅提速、开源全家桶与老人直播一键优化工具箱。支持全国任意宽带/城市的**自动定位本地台 + 并发测速清洗 + 自动安装配置 `mytv-android`**。

---

## 💡 项目初衷

家里几年前买的老旧智能电视（尤其是 1GB 内存、Android 6/7 的老款小米电视）以及给父母长辈用的电视，通常面临三大痛点：
1. **开机广告与系统臃肿**：开机 30 秒广告、屏保弹窗、后台遥测与购物插件常驻，导致遥控器按键延迟、进 App 卡顿；
2. **老人看电视门槛高**：原生桌面满屏套娃会员推荐，长辈只想打开电视直接看央视、省级卫视和本市本地新闻台，却根本找不到入口；
3. **网上直播源大面积失效**：直接套用他人分享的 M3U 清单，跨运营商/跨地区经常转圈卡顿，且不包含自己所在城市的本地台。

**本工具箱与同类方案的核心差异**：
- **100% 可逆防变砖**：所有精简脚本严禁 `pm uninstall` 或修改 `/system`，仅用 `pm disable-user --user 0`（Android 6 非 root 自动降级为无损 `appops WAKE_LOCK ignore` + 强停 + 路由器 DNS 封堵），并配备一一对应的回滚脚本；
- **全国自适应本地频道**：脚本自动识别使用者当前宽带公网 IP 所在省市，动态匹配「**高清央视 + 全国省级卫视 + 本省/本市本地台**」，并用 100 并发拉取真实视频分片测速，确保每一条保留的线路在当前宽带下都能秒开；
- **零体积、开箱复用**：仓库不堆积大体积 APK 与二进制工具，所有开源软件均提供官方 GitHub 链接与架构选型备注；缺失 ADB 或电视未装 `mytv-android` 时，脚本均可**自动下载并部署**。

---

## ✨ 核心特性

- **📺 智能电视直播一键部署（`Update-Live-TV.bat`）**
  - 自动检测本机局域网段，首次运行或带去父母家切换网络时自动提示填入电视 IP，同网段下次直接回车复用；
  - 自动识别电视 CPU 架构（32 位 `armeabi-v7a` / 64 位 `arm64-v8a`），**自动比对 GitHub 最新 Release**，未安装或版本落后时自动下载安装/覆盖更新 `mytv-android`；
  - 自动定位当前公网 IP 所在省市（也支持 `-City` / `-Province` 手动指定），清洗并生成 **高清央视 + 主流卫视 + 本地台** 极速列表（**同时保留 IPv4+IPv6，有公网 IPv6 时优先 IPv6 线路，无 IPv6 自动跳过**）；
  - **仅推送并配置 `mytv-android`**（`/sdcard/tvbox/live.m3u`），按电视硬件分档自动下发流畅优先的最佳解码与直进直播配置（`appStartupScreen = "Live"`，可加 `-BootLaunch` 开启开机自启直进直播，或 `-KeepDashboard` 保留首页）。
- **🧹 全平台通用免 Root「一键清理」&「自动刷新直播源」电视小工具（`android-apps/`）**
  - **`TvCleaner.apk`（`com.tvoptimizer.cleaner`）**：适用于 **Android 5.0+ 全品牌安卓智能电视** 的免 Root 一键清理 App；动态保护当前默认桌面、输入法、已启用无障碍服务及各大品牌核心/投屏/语音包，遥控器一点释放后台缓存并显示可用内存变化；
  - **`MytvLiveUpdater.apk`（`com.tvoptimizer.mytvupdater` v2.2）**：免 Root 电视端自动刷新直播订阅源 App；**仅配置 `mytv-android`**，自动识别 **IPv4 / IPv6 双栈（IPv6 优先，无公网 IPv6 自动跳过）** 与当前省市本地台（可选 `/sdcard/tvbox/region.txt` 覆盖），直连测速优选最快 3 条线路并同步 `:10591` 接口与最佳流畅预设；
  - 两个 APK 均由 GitHub Actions 从 `android-apps/` 源码自动编译签名并附带 `SHA256SUMS.txt` 发布至 [Releases](https://github.com/MightyNight/Xiaomi-TV-Optimizer/releases/latest)，也可通过 `Manage-Smart-TV.bat` 一键自动下载安装。
- **🚀 小米优先 · 全品牌智能电视一键深度优化与去广告（`Manage-Smart-TV.bat`）**
  - 自动识别电视品牌与 Android 版本并加载 `profiles/*.json`（**小米/红米 MIUI TV / 澎湃 OS 优先深度适配**，内置海信/Vidda、TCL/雷鸟、创维/酷开及通用 Android TV 兜底）；
  - 交互式 **7 合 1 菜单**：**一键深度优化与彻底去广告（装开源全家桶 + 彻底关广告/遥测/推送 + 提速 + Aerial 无广告桌面）** / 原生洁净模式 / Aerial 桌面守护 / 仅关广告清缓存 / 一键流畅加速 / 仅装开源全家桶 / **100% 完全还原出厂状态**；
  - 新版小米电视（Android 7.0+）自动执行可逆 `pm disable-user --user 0` + `WAKE_LOCK ignore` + 强停，老旧 Android 6 自动无损降级；
  - **已移除 `FongMi/TV`**，统一按电视 CPU 架构与硬件分档自动抓取并更新至 GitHub 最新 Release：`Aerial TV`（`standard`）+ `LiteCast` + `mytv-android` + `TVBoxOSC`（自动选 `java32` / `java64`）+ **`SmartTube`**（含地区/SponsorBlock 优化指引）+ 可选 **`FlClash`**（Android 7+，运行时交互索要订阅并引导仅代理 SmartTube）；
  - 严格执行双层白名单保护（HDMI 信号源、蓝牙遥控器、系统设置、Wi-Fi、小爱语音、小米互联投屏永不误停）。
- **🛡️ 路由器级小米电视广告拦截规则（`output/ad_domains.txt` & `output/ad_rules.yaml`）**
  - 内置 41 条实机逆向提取的小米电视开机广告、屏保广告与遥测上报域名，可直接导入 AdGuard Home、OpenWrt、Clash/Mihomo 等路由器规则，从网络层彻底阻断广告预加载。

---

## 📦 推荐开源 TV 软件清单（官方链接与选型备注）

为避免大体积二进制文件占用 Git 仓库空间，本仓库**不包含任何 APK 文件**。以下是经过老旧电视与高版本电视实测筛选的开源无广告软件全家桶，请按需从官方 GitHub Releases 下载（完整说明见 [apks/README.md](apks/README.md)）：

| 类别 | 软件名称 | 官方 GitHub 仓库 | 适用系统 / 架构备注 | 选型理由 |
| :--- | :--- | :--- | :--- | :--- |
| **无广告桌面** | **Aerial TV** | [pengchujin/aerial-tv](https://github.com/pengchujin/aerial-tv/releases) | Android 5.0+（通用 `aerial-standard.apk`） | 界面清爽极简，大图标对老人极其友好；支持开机守护、壁纸替换与 ADB 常开 |
| **纯看电视直播** | **mytv-android** | [mytv-android/mytv-android](https://github.com/mytv-android/mytv-android/releases) | Android 6.0+（按电视选 `armeabi-v7a` 或 `arm64-v8a` 的 `original` 版） | **老人看直播首选**：启动直进电视画面、遥控器上下键换台；支持自动更新与 `:10591` 一键写入 IPv6 优先配置 |
| **综合点播/影视** | **TVBoxOSC** | [j4Uq/TVBoxOSC](https://github.com/j4Uq/TVBoxOSC/releases) | Android 4.4+（按架构自动选 `java32` / `java64`） | 已取代 `FongMi/TV`，全版本安卓电视兼容、包体轻（~19 MB）、低内存与 Amlogic 表现稳定；支持交互式推送个人合法配置地址 |
| **YouTube TV** | **SmartTube** | [yuliskov/SmartTube](https://github.com/yuliskov/SmartTube/releases) | Android 4.2+（按架构自动选 `armeabi-v7a` / `arm64-v8a`） | 免 GMS、无广告、扫码登录、SponsorBlock；Android 7+ 自动停用易崩溃的 `UpdateChannelsReceiver` |
| **轻量代理（可选）** | **FlClash** | [chen08209/FlClash](https://github.com/chen08209/FlClash/releases) | **Android 7.0+ (SDK 24+)**（选 `armv7` / `arm64`） | Mihomo 内核、直吃 Clash 订阅；脚本运行时交互索要订阅地址（不落盘不入库）并引导仅代理 SmartTube。Android 6 请改用 [sing-box SFA](https://github.com/SagerNet/sing-box/releases) `legacy-android-5` |
| **轻量无广告投屏** | **LiteCast** | [Jaqennn/LiteCast](https://github.com/Jaqennn/LiteCast/releases) | Android 5.0+（通用版） | 零广告替代乐播投屏，支持 iPhone/iPad AirPlay 镜像与手机视频 App DLNA 投屏 |
| **通用免 Root 一键清理** | **TvCleaner**（本仓库源码） | [本仓库 Releases](https://github.com/MightyNight/Xiaomi-TV-Optimizer/releases/latest) | **Android 5.0+ 全品牌通用（免 Root）** | 动态保护桌面/输入法/无障碍服务/投屏/语音，一点温和释放后台内存 |
| **直播源自动刷新工具** | **MytvLiveUpdater**（本仓库源码） | [本仓库 Releases](https://github.com/MightyNight/Xiaomi-TV-Optimizer/releases/latest) | **Android 5.0+ 通用（免 Root，双栈 IPv6 优先）** | 仅配 `mytv-android`，自动定位省市与 IPv6、直连测速优选 3 线并同步直进直播 |
| **ADB 调试工具** | **Android Platform-Tools** | [Google 官方下载](https://developer.android.com/tools/releases/platform-tools) | Windows / macOS / Linux | **无需手动折腾**：首次运行本仓库脚本若未检测到 ADB，会自动询问一键下载解压至 `tools/platform-tools/` |

> **统一推荐组合**：`Aerial TV`（无广告桌面）+ `mytv-android`（纯直播，IPv6 优先）+ `TVBoxOSC`（`java32` / `java64`）+ `SmartTube` + `LiteCast` + 可选 `FlClash`（Android 7+，仅代理 SmartTube）。
>
> **外部参考索引**：TV 应用与 TVBox 接口参考可自行查阅社区仓库 [youhunwl/TVAPP](https://github.com/youhunwl/TVAPP)（本仓库不内置、不托管任何第三方点播源，请自行甄别合规性）。

---

## 🛠️ 前置要求

1. **电脑端**：Windows 10 / 11，已安装 **[Node.js 18+](https://nodejs.org/)**（用于 100 并发测速清洗与接口写入）。
2. **网络环境**：电脑与智能电视连接在**同一个局域网（同一路由器 Wi-Fi/网线）**下。
   - 💡 *强烈建议在路由器后台开启 **IPv6**，开启后高清央视频道秒开率与画质可显著提升。*
3. **电视端**：在电视「设置 → 关于 → 连续点击产品型号 5~7 次开启开发者模式 → 账号与安全/开发者选项 → 开启 **ADB 调试**」。

---

## 🚀 快速上手

### 1. 获取工具箱

```bash
git clone https://github.com/MightyNight/Xiaomi-TV-Optimizer.git
cd Xiaomi-TV-Optimizer
```

> 没有安装 Git？也可以直接前往 [Releases](https://github.com/MightyNight/Xiaomi-TV-Optimizer/releases/latest) 下载最新 ZIP 压缩包并解压。

### 2. 一键部署/更新电视直播源（通用所有 Android TV）

直接双击根目录下的 **`Update-Live-TV.bat`**（或在终端执行 `powershell -ExecutionPolicy Bypass -File .\scripts\update-tv-live.ps1`）：

1. 若本机未安装 ADB，按提示输入 `Y` 自动从 Google 官方下载便携版；
2. 按提示输入电视的局域网 IP（例如 `192.168.1.105`），首次连接请在电视屏幕弹窗用遥控器勾选「一律允许」并确认；
3. 脚本自动检查并按架构安装 `mytv-android`，随后自动识别当前城市并并发测速清洗「**央视 + 省级卫视 + 本市/本省本地台**」；
4. 自动推送至电视并配置完成，完成后直接拿遥控器即可观看！

**进阶：手动指定城市（例如在异地提前帮父母家生成清单）**

```powershell
# 异地提前帮父母家生成清单
powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\update-tv-live.ps1 -City "成都" -Province "四川"

# 同时开启 MYTV 开机自启 + 打开直进直播频道（老人最省心）
powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\update-tv-live.ps1 -BootLaunch
```

### 3. 小米及全品牌电视一键深度优化、去广告与提速

直接双击根目录下的 **`Manage-Smart-TV.bat`**，脚本会自动识别品牌与 Android 版本并展示 7 合 1 菜单：
- **`[1]` 一键深度优化与彻底去广告（强烈推荐新电视 / 父母家新版小米电视首次使用）**：自动安装/更新最新开源无广告全家桶（`Aerial TV` + `LiteCast` + `mytv-android` + `TVBoxOSC` + `SmartTube` + 可选 `FlClash`）→ 启用 Aerial 守护与 ADB 常开 → 彻底停用所有命中的广告/遥测/推送/购物/乐播包 + 关动画提速 + 清缓存 → 经你遥控器实测 Aerial 正常后可选可逆停用原厂桌面；
- **`[2]` 原生洁净模式**：保留原厂桌面与必要功能，彻底停用/强停广告与无关插件 + 清广告缓存；
- **`[3]` Aerial 无广告桌面模式**：启用/修复 Aerial 桌面守护 + ADB 常开 + 清广告缓存；
- **`[4]` 仅彻底关闭广告与清缓存（不切换桌面）**；
- **`[5]` 一键流畅加速**：关闭系统窗口/过渡动画、释放系统缓存、禁止广告唤醒；
- **`[6]` 仅安装/更新开源无广告全家桶**（本地 `apks/` 离线优先命中，缺失自动从 GitHub 下载）；
- **`[7]` 100% 完全还原出厂状态**：一键关闭守护并恢复所有系统组件与动画。

> 社区共建：如果你使用的是未收录品牌电视，可运行 `powershell -ExecutionPolicy Bypass -File .\scripts\export-profile-draft.ps1` 脱敏导出品牌包清单草案，欢迎提交 PR 新增 `profiles/<brand>.json`。

### 4. 路由器级拦截广告域名（强烈推荐）

将 `output/ad_domains.txt`（纯域名列表）或 `output/ad_rules.yaml`（Clash/Mihomo 规则）导入家中路由器或 AdGuard Home，可彻底阻断小米电视开机预加载广告与后台统计上报。

---

## 🔄 检查与更新

本工具箱内置轻量级在线版本检测（默认 `notify` 模式，24 小时节流缓存，离线自动跳过）：

```bash
# 手动检查新版本
node scripts/check-update.mjs --force --verbose

# 一键拉取最新版本（仅在干净 Git 工作区执行 fast-forward，绝不覆盖本地改动）
node scripts/check-update.mjs --apply
```

如需关闭自动更新提醒，可设置环境变量 `DISABLE_UPDATE_CHECK=1`。

---

## 📂 目录结构

```text
Xiaomi-TV-Optimizer/
├── Manage-Smart-TV.bat          # 【根目录双击入口】全品牌（小米优先）一键深度优化、去广告与提速
├── Update-Live-TV.bat           # 【根目录双击入口】智能电视直播一键部署与测速更新
├── profiles/                    # 小米优先 · 跨品牌声明式规则库（自动匹配加载）
│   ├── xiaomi.json              # 小米 / 红米智能电视 (MIUI TV / 澎湃 OS) [优先]
│   ├── hisense.json             # 海信 / Vidda 智能电视 (JUUI)
│   ├── tcl.json                 # TCL / 雷鸟智能电视
│   ├── skyworth.json            # 创维 / 酷开智能电视 (Coocaa)
│   └── generic.json             # 通用 Android TV / 电视盒子安全兜底
├── apks/
│   └── README.md                # 开源 TV 软件官方 GitHub 链接、版本与架构选型备注（本地可放离线 APK）
├── tools/
│   └── README.md                # ADB Platform-Tools 说明（脚本支持首次运行一键自动下载）
├── output/
│   ├── ad_domains.txt           # 41 条实机逆向提取的小米电视广告与遥测域名（纯文本）
│   ├── ad_rules.yaml            # Clash / Mihomo 路由器广告拦截规则
│   └── tvbox/
│       └── config.example.json  # TVBoxOSC 本地合法配置示例模板
├── scripts/
│   ├── tv-manage.ps1            # 跨品牌 Profile 驱动核心引擎（7 合 1 交互优化与 100% 回滚）
│   ├── install-tv-suite.ps1     # 开源全家桶自动分流安装器（离线优先 + GitHub 按架构下载）
│   ├── update-tv-live.ps1       # 直播自动部署核心脚本（自动装 mytv + 自动城市匹配 + 推送配置）
│   ├── clean-cn-tv.mjs          # 全国 IP 自动定位 + 100 并发分片测速直播源清洗引擎
│   ├── build-tvbox-local.mjs    # 同步生成 TVBoxOSC 本地 live.m3u / live.txt / config.json
│   ├── common-adb.ps1           # 公共 ADB 自动下载、局域网 IP 识别与品牌 Profile 匹配模块
│   ├── export-profile-draft.ps1 # 社区共建：脱敏导出任意品牌电视包清单草案
│   ├── debloat.ps1 / rollback.ps1           # 小米电视独立可逆精简与一键回滚脚本
│   ├── debloat_cast.ps1 / rollback_cast.ps1 # 乐播冗余投屏独立可逆停用与回滚脚本
│   └── check-update.mjs         # GitHub 在线更新检测脚本
├── CHANGELOG.md
├── LICENSE
├── README.md
└── README.en.md
```

---

## ❓ 常见问题 (FAQ)

- **Q：为什么 Android 6.0.1 老款小米电视执行 `debloat.ps1` 时提示 `SecurityException`？**
  - A：Android 6 非 root 的 `shell (uid=2000)` 权限不支持 `pm disable-user --user 0`。本工具箱坚持 **100% 可逆红线（绝不使用不可逆卸载）**，针对 Android 6 机型请直接使用 `Manage-Smart-TV.bat` 中的 `[3]` Aerial 无广告桌面守护 + `[5]` 一键流畅加速（关闭动画 + `WAKE_LOCK ignore` + 强停广告进程），并配合路由器导入 `output/ad_domains.txt`，即可获得同等清爽流畅体验。
- **Q：更换宽带或带去父母家（比如从移动换到联通/电信）能直接用吗？**
  - A：完全可以！带着文件夹到父母家连上同一 Wi-Fi 后，双击根目录 `Update-Live-TV.bat`，脚本会自动识别新网段并提示填入父母家电视 IP，按父母家的宽带重新测速清洗最优秒开线路，并自动切换为父母所在城市的本地频道。
- **Q：为什么有些央视高清源速度特别快？**
  - A：国内主流运营商已全面支持双栈 IPv6，在路由器后台开启 IPv6 后，脚本会自动探测到本机 IPv6 能力并纳入高清 IPv6 公开直播源一起测速，通常延迟低至 30~80ms。

---

## ⚖️ 免责声明与开源协议

- 本项目仅包含开源自动化脚本与公开网络域名拦截规则，**不内置、不托管、不传播任何侵权点播接口、爬虫 Jar 或盗版内容**；直播源清洗脚本仅聚合公开社区维护的公开电视频道列表并做连通性测速。
- 本项目基于 [MIT License](LICENSE) 开源，欢迎 Star、Issue 与 PR。
