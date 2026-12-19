# Changelog

All notable changes to this project will be documented in this file.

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
