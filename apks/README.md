# 开源智能电视软件官方下载与选型指南 (`apks/`)

为保持 GitHub 仓库轻量，本目录**不上传任何 `.apk` 二进制文件**（`.gitignore` 已忽略 `apks/*.apk`）。  
运行 `Manage-Smart-TV.bat` / `Update-Live-TV.bat` 时，脚本会**自动查询 GitHub 最新 Release 并与电视已安装版本对比**，缺失或版本落后时自动按电视 CPU 架构（32/64 位）下载安装或覆盖更新；离线环境下则自动回退读取本目录的缓存 APK。

---

## 1. 无广告极简桌面：Aerial TV
- **官方仓库**：https://github.com/pengchujin/aerial-tv
- **下载入口**：https://github.com/pengchujin/aerial-tv/releases
- **推荐文件**：`aerial-standard.apk`
- **适用系统**：Android 5.0+（通用 32/64 位）
- **备注**：界面清爽无广告，适合老人使用；支持桌面守护（`HomeGuardService` + `RevivalListener`）与保持 ADB 常开。

## 2. 纯电视直播（老人首选）：mytv-android
- **官方仓库**：https://github.com/mytv-android/mytv-android
- **下载入口**：https://github.com/mytv-android/mytv-android/releases
- **推荐文件**：
  - 32 位电视（`armeabi-v7a`）：`mytv-android-tv-*-armeabi-v7a-sdk23-original.apk`
  - 64 位电视（`arm64-v8a`）：`mytv-android-tv-*-arm64-v8a-sdk23-original.apk`
- **适用系统**：Android 6.0+（SDK 23+）
- **备注**：运行 `Update-Live-TV.bat` 会自动更新至最新版、按当前网络测速清洗 **IPv4+IPv6 双栈且 IPv6 优先** 的直播源，仅配置 MYTV（`/sdcard/tvbox/live.m3u`），并按电视硬件自动下发流畅优先的最佳解码与直进直播配置。

## 3. 轻量综合影视/点播端：TVBoxOSC（已取代 FongMi/TV）
- **官方仓库**：https://github.com/j4Uq/TVBoxOSC
- **下载入口**：https://github.com/j4Uq/TVBoxOSC/releases
- **推荐文件**：32 位选 `*-java32.apk`；64 位选 `*-java64.apk`
- **适用系统**：Android 4.4+（`minSdk 19`），全版本安卓电视通吃
- **备注**：体积轻（~19 MB）、低内存兼容性极佳、在 Amlogic 等芯片上表现稳定；本仓库不内置任何第三方点播源，安装时支持交互式粘贴你自己的配置地址（`http(s)://` 或 `clan://localhost/`）并自动推送至 `:9978` / `:9979`。社区应用与配置参考索引可自行查阅：[youhunwl/TVAPP](https://github.com/youhunwl/TVAPP)（第三方外部仓库，请自行甄别内容与合规性）。

## 4. YouTube TV 无广告客户端：SmartTube
- **官方仓库**：https://github.com/yuliskov/SmartTube
- **下载入口**：https://github.com/yuliskov/SmartTube/releases
- **推荐文件**：`SmartTube_stable_*_armeabi-v7a.apk`（32 位）或 `SmartTube_stable_*_arm64-v8a.apk`（64 位）
- **适用系统**：Android 4.2+（`minSdk 17`），免 Google 服务框架（GMS）
- **备注**：脚本会自动加电池优化白名单，并在 Android 7+ 停用易在精简 ROM 崩溃的 `UpdateChannelsReceiver`。若在 `apks/SmartTubeBackup/` 放入预制备份，也会自动推送到电视 `/sdcard/SmartTubeBackup/` 方便一键还原（含地区、SponsorBlock、画质预设）。

## 5. 轻量代理客户端（可选，仅代理 SmartTube）：FlClash
- **官方仓库**：https://github.com/chen08209/FlClash
- **下载入口**：https://github.com/chen08209/FlClash/releases
- **推荐文件**：`FlClash-*-android-armv7.apk`（32 位）或 `FlClash-*-android-arm64.apk`（64 位）
- **适用系统**：**Android 7.0+（`minSdk 24+`）**
- **备注**：Mihomo 内核，界面对遥控器较友好且直吃 Clash YAML 订阅。脚本会在运行时交互式索要订阅地址（绝不写入仓库或日志），通过 `flclash://install-config` 导入并引导你在 **设置 → 访问控制** 中设为 **仅代理 SmartTube (`org.smarttube.stable`)**。
- **Android 6 及以下老电视替代方案**：`FlClash` 不支持 SDK 23，请改用 [SagerNet/sing-box](https://github.com/SagerNet/sing-box/releases) 的 `SFA-*-legacy-android-5-armeabi-v7a.apk`（约 31 MB），或在路由器旁挂局域网 HTTP 代理。

## 6. 轻量无广告投屏接收端：LiteCast
- **官方仓库**：https://github.com/Jaqennn/LiteCast
- **下载入口**：https://github.com/Jaqennn/LiteCast/releases
- **推荐文件**：最新 Release 通用 `LiteCast.apk`
- **适用系统**：Android 5.0+

## 7. 全品牌通用免 Root 一键清理：TvCleaner（本仓库自研）
- **源码目录**：`android-apps/tv-cleaner/`
- **下载入口**：https://github.com/MightyNight/Xiaomi-TV-Optimizer/releases/latest（`TvCleaner.apk`）
- **适用系统**：Android 5.0+（SDK 21+），32/64 位通用，免 Root

## 8. 直播源自动刷新双栈助手：MytvLiveUpdater（本仓库自研）
- **源码目录**：`android-apps/mytv-live-updater/`
- **下载入口**：https://github.com/MightyNight/Xiaomi-TV-Optimizer/releases/latest（`MytvLiveUpdater.apk`）
- **适用系统**：Android 5.0+（SDK 21+），32/64 位通用，免 Root
- **备注**：**仅配置 `mytv-android`**，自动识别 IPv4+IPv6 双栈并 **IPv6 优先排序**（无公网 IPv6 自动跳过），写入 `/sdcard/tvbox/live.m3u` 并实时同步 `:10591` 接口。

---

## 如何查看电视 CPU 架构与 Android 版本？

连接 ADB 后运行以下命令即可确认：

```bash
adb shell getprop ro.product.cpu.abi        # 输出 armeabi-v7a (32位) 或 arm64-v8a (64位)
adb shell getprop ro.build.version.sdk      # 输出 23=Android 6, 24=Android 7, 28=Android 9, 34=Android 14 ...
```
