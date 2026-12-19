# Changelog

All notable changes to this project will be documented in this file.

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
