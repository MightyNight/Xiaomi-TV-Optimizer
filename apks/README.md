# 开源智能电视软件官方下载与选型指南 (`apks/`)

为保持 GitHub 仓库轻量，本目录**不上传任何 `.apk` 二进制文件**（`.gitignore` 已忽略 `apks/*.apk`）。  
如果你需要在离线环境批量部署，可从下方官方 GitHub Releases 下载对应 APK 并放入本目录，脚本会自动优先命中本地缓存。

---

## 1. 无广告极简桌面：Aerial TV
- **官方仓库**：https://github.com/pengchujin/aerial-tv
- **下载入口**：https://github.com/pengchujin/aerial-tv/releases
- **推荐文件**：`aerial-standard.apk`
- **适用系统**：Android 5.0+（通用 32/64 位）
- **备注**：界面极其清爽，无任何推荐流和广告，大图标特别适合家里老人；支持开机自启守护（`HomeGuardService` + `RevivalListener`）以及保持 ADB 常开。

## 2. 纯电视直播（老人首选）：mytv-android
- **官方仓库**：https://github.com/mytv-android/mytv-android
- **下载入口**：https://github.com/mytv-android/mytv-android/releases
- **推荐文件**：
  - 老旧 32 位电视（`armeabi-v7a`）：`mytv-android-tv-*-armeabi-v7a-sdk23-original.apk`
  - 较新 64 位电视（`arm64-v8a`）：`mytv-android-tv-*-arm64-v8a-sdk23-original.apk`
- **适用系统**：Android 6.0+ (SDK 23+)
- **备注**：**无需手动下载**！直接双击根目录的 `Update-Live-TV.bat` 时，若电视未安装，脚本会自动识别电视架构并从 GitHub Releases 拉取最新版安装，同时自动配置本地极速直播源、台标与 EPG 节目单。

## 3. 老旧电视点播/直播兼容版：TVBoxOSC
- **官方仓库**：https://github.com/j4Uq/TVBoxOSC
- **下载入口**：https://github.com/j4Uq/TVBoxOSC/releases
- **推荐文件**：老旧 Android 5/6 32 位电视推荐 `*-java32.apk`
- **适用系统**：Android 4.4+ (`minSdk 19`)
- **备注**：对低配 1GB 内存、Android 6 老旧电视兼容性极佳；运行 `Update-Live-TV.bat` 时会同步推送 `/sdcard/tvbox/live.txt`，可在 TVBoxOSC 中直接读取本地直播源。

## 4. 高版本电视现代影视端：FongMi / TV（影视）
- **官方仓库**：https://github.com/FongMi/TV
- **下载入口**：https://github.com/FongMi/TV/releases
- **推荐文件**：`leanback-armeabi_v7a.apk`（32 位）或 `leanback-arm64_v8a.apk`（64 位）
- **适用系统**：**仅限 Android 7.0+ (`minSdk 24+`)**
- **备注**：UI 现代、解码性能强、社区活跃。如果家里的电视是 Android 7 及以上版本，推荐用它替代 TVBoxOSC；若电视为 Android 6.0 及以下，请继续使用上方的 TVBoxOSC。

## 5. 轻量无广告投屏接收端：LiteCast
- **官方仓库**：https://github.com/Jaqennn/LiteCast
- **下载入口**：https://github.com/Jaqennn/LiteCast/releases
- **推荐文件**：最新 Release 通用 `LiteCast.apk`
- **适用系统**：Android 5.0+
- **备注**：零广告替代自带乐播投屏，支持苹果设备 AirPlay 屏幕镜像与主流视频 App 的 DLNA 投屏。建议在安装后将其加入电池优化白名单以随时待命。

## 6. 全品牌通用免 Root 一键清理：TvCleaner（本仓库自研）
- **源码目录**：`android-apps/tv-cleaner/`
- **下载入口**：https://github.com/MightyNight/Xiaomi-TV-Optimizer/releases/latest（`TvCleaner.apk`）
- **适用系统**：**Android 5.0+ (SDK 21+)**，32/64 位通用，全品牌安卓智能电视通用（免 Root）
- **备注**：自动保护当前默认桌面、默认输入法、已启用无障碍服务及各大品牌核心/投屏/语音包。运行 `Manage-Smart-TV.bat` 全家桶安装时会自动拉取安装。

## 7. 直播源自动刷新双栈助手：MytvLiveUpdater（本仓库自研）
- **源码目录**：`android-apps/mytv-live-updater/`
- **下载入口**：https://github.com/MightyNight/Xiaomi-TV-Optimizer/releases/latest（`MytvLiveUpdater.apk`）
- **适用系统**：**Android 5.0+ (SDK 21+)**，32/64 位通用，免 Root，**IPv4 + IPv6 双栈**
- **备注**：自动检测当前公网 IP 所在省市与 IPv6 连通性，支持可选 `/sdcard/tvbox/region.txt`（如 `成都,四川`）手动指定地区；测速后自动写入 `/sdcard/tvbox/live.m3u` 与 `live.txt` 并同步 `mytv-android`（默认 `appStartupScreen = "Live"`）。运行 `Manage-Smart-TV.bat` 时会自动安装并预授存储权限。

---

## 如何查看电视 CPU 架构与 Android 版本？

连接 ADB 后运行以下命令即可确认：

```bash
adb shell getprop ro.product.cpu.abi        # 输出 armeabi-v7a (32位) 或 arm64-v8a (64位)
adb shell getprop ro.build.version.sdk      # 输出 23=Android 6, 24=Android 7, 28=Android 9 ...
```
