# Changelog

All notable changes to this project will be documented in this file.

## v2.3.0 (2027-01-01)

### 新增与变更 (Added & Changed)
- **`MytvLiveUpdater.apk` 大版本升级至 v3.5（纯直播双栈 + 三网精选 + 影视轮播与海外英语）**：
  - **总清单源头审计精简与三网扩展**：剔除 11 个失效、空壳、重度点播/音频污染源（如 `fanmingming-v6`、`zbds-v6`、`BigBigGrandG`、`iyouhun`、`Kimentanm`、`suxuang` 等），扩展并置顶江苏移动/联通、安徽联通、浙江移动电信、北京联通/移动及全国汇总等 **16 个主力源**（保留 `iptv-org/zho` 与 `Free-TV` 仅作扩展频道来源，不挤占国内主力频道名额）。
  - **5 层纯直播严格过滤（彻底拦截点播与僵尸假直播）**：预过滤 `.mp4`/`.mkv`/`.mp3`、`/upic/`、`kwimgs.com`、`/vod/`、`playseek=`、`VOD` 分组及过期 `RTS=` token；阶段 A 校验 `Content-Type`、大体积 Range 文件、Master Playlist 解包（优先 ≤6.5Mbps）、`#EXT-X-ENDLIST` / `PLAYLIST-TYPE:VOD/EVENT`、`#EXTINF > 25` 与 `#EXT-X-PROGRAM-DATE-TIME` 新鲜度（±20 分钟，拦截几年冻结的僵尸假直播）；阶段 B 检测分片 `ftyp` 伪装 MP4 魔数并对无 `PDT` 的 HLS 做序列滚动校验。
  - **自适应低并发防误杀 + 轮询双栈探测 + 慢源保底补齐**：按设备内存/系统自动分档（低配 RAM ≤ 1.5GB 或 API ≤ 25：阶段 A `12` 线程 / 阶段 B **`2`** 线程；高配：阶段 A `16` 线程 / 阶段 B **`4`** 线程），并改为按频道轮询交叉探测（本地台置顶、第 1 条 IPv6 + 第 1 条 IPv4 优先）及宽松复检保底通道，杜绝老旧电视并发拥塞误杀好源，测速全程 `FLAG_KEEP_SCREEN_ON` 防息屏。
  - **每台最多 2 条最优源 + 双栈跨网容灾**：`MAX_PER_CHANNEL = 2`（双栈设备第 1 位最快 IPv6、第 2 位最快 IPv4 容灾；纯 IPv4 设备保留最快 2 条 IPv4）。
  - **新增 2 个精选扩展分组**：`影视轮播`（精选 `CHC` / `Celestial` / 第一剧场 / 风云剧场 / 东森电影等）与 `海外英语`（精选 `NHK WORLD` / `France 24` / `Al Jazeera` / `Bloomberg` / `BBC` / `CNN` / `DW` / `CGTN` 等，严格排除 `VOD Italy` 等点播）。
  - **分组对齐与自动双端同步**：央视/卫视分组名对齐 HTV 默认的 `央视` / `卫视` 并过滤纯音频广播台；补齐 **MYTV（`:10591`）未启动自动唤醒同步**（重置缓存并自动清理失效 `webview_demo.m3u` 与重复 `countries/cn.m3u`），同时支持 **HTV（`:10381`）** 自动推送与本机 `127.0.0.1:18888/live.m3u` 服务。

## v2.2.1 (2026-12-28)

### 优化 (Changed)
- 升级 GitHub Actions 发布流水线至最新主版本（`actions/checkout@v7`、`actions/setup-node@v7` / Node.js 24、`actions/setup-java@v6`、`softprops/action-gh-release@v3`），消除 Node.js 20 与旧版 Action 弃用警告。

## v2.2.0 (2026-12-28)

### 新增与变更 (Added & Changed)
- **全家桶精简统一并自动更新至 GitHub 最新 Release（`scripts/install-tv-suite.ps1`、`scripts/common-adb.ps1`）**：
  - **移除 `FongMi/TV`**，全平台统一为：`Aerial TV`（`standard`）+ `LiteCast` + `mytv-android` + `TVBoxOSC`（按 32/64 位自动匹配 `java32` / `java64`）+ **`SmartTube`** + 可选 **`FlClash`** + 自研 `TvCleaner` / `MytvLiveUpdater`；
  - 安装前自动读取电视当前 `versionName` 与 GitHub `releases/latest` 对比，低于最新版自动下载覆盖更新（离线回退 `apks/`）。
- **新增 `SmartTube` 与可选 `FlClash`（仅代理 SmartTube）集成**：
  - `SmartTube`（`org.smarttube.stable`）：自动加入电池优化白名单，Android 7+ 自动停用易崩溃的 `UpdateChannelsReceiver`，支持自动推送 `apks/SmartTubeBackup/`，并输出「首页显示国家/地区 + SponsorBlock 默认开启 + 流畅画质」优化指引；
  - `FlClash`（`com.follow.clash`，Android 7.0+ / SDK 24+）：支持运行时交互式索要订阅地址（绝不写入仓库或日志），通过 `flclash://install-config` 拉起导入并引导开启访问控制仅代理 `SmartTube`（Android 6 老电视提示改用 `sing-box SFA legacy-android-5` 或局域网代理）。
- **TVBoxOSC 可选自定义接口推送与硬件分档优化**：不内置任何第三方盗版点播源，支持交互式粘贴个人配置地址（`http(s)://` 或 `clan://localhost/`）并自动通过 `:9978` / `:9979` 推送，同时按内存与芯片平台（含 Amlogic）输出 `TextureView` / `SurfaceView` 等最佳预设。
- **直播更新仅配置 `mytv-android` 且 IPv6 优先（`scripts/clean-cn-tv.mjs`、`scripts/update-tv-live.ps1`、`MytvLiveUpdater` v2.2）**：
  - 停止生成/推送 TVBox 直播文件 `live.txt`，专心配置 `mytv-android`（`/sdcard/tvbox/live.m3u`）；
  - 保留 IPv4 + IPv6 双栈测速（每台最多保留 3 条线路），**检测到公网 IPv6 时按「IPv6 优先 → 再按延迟最低」排序**（无公网 IPv6 自动跳过全部 IPv6 源）；
  - `update-tv-live.ps1` 同步支持自动检查更新 `mytv-android` 最新版，并按硬件分档（低/中/高配）自动写入 `MEDIA3` + `SURFACE_VIEW` + `stopPreviousMediaItem=true` + 关预览动画等最优配置。

## v2.1.0 (2026-12-23)

### 新增 (Added)
- **全品牌通用免 Root「一键清理」电视 App（`android-apps/tv-cleaner/` → `TvCleaner.apk`）**：
  - 兼容 **Android 5.0+（API 21+）** 所有安卓智能电视平台（32/64 位通用、零 Root 依赖），基于系统原生 `ActivityManager.killBackgroundProcesses()` 温和释放后台缓存进程并实时弹窗展示可用内存变化；
  - 动态保护当前默认 HOME 桌面、当前输入法、已启用无障碍服务（如 Aerial 桌面守护/语音助手），并内置小米/红米、海信/Vidda、TCL/雷鸟、创维/酷开、Google TV、Aerial TV 与 LiteCast 等核心白名单，彻底避免误杀系统服务。
- **自动刷新直播订阅源电视 App（`android-apps/mytv-live-updater/` → `MytvLiveUpdater.apk`）**：
  - 兼容 **Android 5.0+（API 21+）**、免 Root、完整支持 **IPv4 + IPv6 双栈自动识别与直连测速**（含 5 个 IPv6 专属直播源），无 IPv6 环境下自动降级纯 IPv4；
  - 自动根据当前宽带公网 IP 识别省市匹配本地台（亦支持 `/sdcard/tvbox/region.txt` 手动覆盖城市），对真实 HLS 分片测速并每台优选最快 3 条备用线路；
  - 自动原子写入 `/sdcard/tvbox/live.m3u` 与 `live.txt`，若 `mytv-android` 正在运行则通过本机 `:10591` 接口实时同步配置并自动设默认直进直播画面；针对 Android 5/6 老旧系统内置 TLS 兼容及 ASCII `[OK]`/`[--]` 状态符号（杜绝缺字方框）。
- **GitHub Actions 云端自动构建与附件发布**：`release.yml` 现会在打 `v*` 标签时自动编译签名 `TvCleaner.apk` 与 `MytvLiveUpdater.apk`，与工具箱 ZIP 及 `SHA256SUMS.txt` 一并发布至 Releases；仓库源码仍保持零二进制轻量结构。
- **MYTV 默认开机直进直播频道（老人友好）**：
  - `scripts/update-tv-live.ps1` 在推送配置时默认将 `appStartupScreen` 设为 `"Live"`（打开 MYTV 跳过首页卡片直接播放直播频道，遥控器上下键即可换台），可通过 `-KeepDashboard` 保留默认首页；
  - 新增 `-BootLaunch` 可选参数，一键开启 `appBootLaunch = true`（支持开机自启直进直播）。

### 优化 (Changed)
- `scripts/install-tv-suite.ps1` 新增自动检查并安装 `TvCleaner.apk` 与 `MytvLiveUpdater.apk`（本地 `apks/` 优先，缺失自动从本仓库最新 GitHub Release 拉取并自动预授存储权限）。

## v2.0.0 (2026-12-20)

### 新增 (Added)
- **小米优先 · 全品牌智能电视通用优化架构（`profiles/*.json`）**：
  - 新增声明式品牌画像库，连接 ADB 后自动识别电视品牌与 Android 版本，**小米/红米（MIUI TV / 澎湃 OS）优先深度适配**（`profiles/xiaomi.json`），同时内置海信/Vidda（`hisense.json`）、TCL/雷鸟（`tcl.json`）、创维/酷开（`skyworth.json`）及通用 Android TV 安全兜底（`generic.json`）；
  - 新增 `scripts/export-profile-draft.ps1` 社区共建工具，支持一键脱敏导出任意品牌电视的广告/推送包草案。
- **一键深度优化向导与彻底关广告（`Manage-Smart-TV.bat` / `tv-manage.ps1` `[1]`）**：
  - 新版小米电视（Android 7.0+ / SDK ≥ 24）自动对本机实际命中的广告、遥测、推送、屏保、购物与乐播包执行 `pm disable-user --user 0` + `WAKE_LOCK ignore` + 强停 + 清理广告缓存，100% 可逆；
  - 仅在遥控器实测 `Aerial TV` 无广告桌面可用并经人工确认后，才提供可选停用原厂桌面（防变砖红线），并支持一键 100% 还原出厂状态。
- **开源无广告全家桶自动分流安装器（`scripts/install-tv-suite.ps1`）**：
  - 优先命中本地 `apks/` 离线缓存，缺失或更换架构时自动从 GitHub Releases 下载并安装：`Aerial TV` + `LiteCast`（自动加电池白名单）+ 按 Android 版本自动分流（Android 7.0+ 自动装 `FongMi/TV`，Android 6 及以下自动装 `TVBoxOSC`）。

### 优化 (Changed)
- 仓库更名为 `Xiaomi-TV-Optimizer`，强化「小米电视优先 + 全品牌兼容」定位与中英双语检索体验；
- 保留 `Manage-Xiaomi-TV.bat` 入口并新增 `Manage-Smart-TV.bat` 通用入口；全流程先读取本机真实已安装包并做系统白名单二次校验，避免对不存在的包报错或误停信号源/设置。

## v1.0.0 (2026-12-19)

### 新增 (Added)
- **老旧智能电视一键去广告与提速工具**：支持小米电视 100% 可逆精简（`debloat.ps1` / `rollback.ps1`）、原生冗余投屏组件清理（`debloat_cast.ps1` / `rollback_cast.ps1`）、一键流畅加速与桌面模式切换（`Manage-Xiaomi-TV.bat` / `tv-manage.ps1`）。
- **智能电视直播源一键部署与自动城市匹配（`Update-Live-TV.bat` / `update-tv-live.ps1`）**：
  - 自动检测当前宽带公网 IP 所在省市，动态匹配并清洗「高清央视 + 全国省级卫视 + 本省/本市本地台」；
  - 100 并发真实视频分片测速，去重并优选每频道当前宽带最快秒开线路；
  - 首次运行或换网段自动引导输入电视 IP，自动按电视 32/64 位架构下载安装 `mytv-android` 并写入本地配置、台标与 EPG；
  - 同步生成 TVBoxOSC 兼容的本地直播配置（`live.m3u` / `live.txt` / `config.json`）。
- **路由器级广告拦截规则**：内置 41 条实机逆向提取的小米电视广告与遥测域名（`output/ad_domains.txt` 与 Clash/Mihomo 格式 `output/ad_rules.yaml`）。
- **轻量无二进制仓库与在线更新检测**：所有 APK 与 ADB 工具均提供官方 GitHub/Google 下载链接与版本架构选型备注，缺失 ADB 时脚本支持一键自动下载；内置 `scripts/check-update.mjs` 在线更新提醒。
