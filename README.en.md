[中文](README.md) | **English**

# Xiaomi-TV-Optimizer

[![License: MIT](https://img.shields.io/badge/License-MIT-green.svg)](LICENSE)
[![Latest Release](https://img.shields.io/github/v/release/MightyNight/Xiaomi-TV-Optimizer)](https://github.com/MightyNight/Xiaomi-TV-Optimizer/releases/latest)
[![Platform](https://img.shields.io/badge/Platform-Windows%20%7C%20Android%20TV-blue.svg)](#prerequisites)

> A **Xiaomi-first, multi-brand Smart TV** reversible debloating, ad-blocking, speed-boosting, open-source app suite, and elder-friendly Live TV automation toolkit (built-in profiles for Xiaomi/Redmi, Hisense/Vidda, TCL/FFalcon, Skyworth/Coocaa, and Generic Android TV).

---

## 💡 Why This Project

Older Smart TVs (such as 1GB RAM Xiaomi TVs running Android 6/7) and TVs set up for elderly family members often suffer from:
1. **Heavy ads & sluggish UI**: Boot ads, screensaver popups, and background telemetry/shopping plugins slow down remote navigation.
2. **Complex UI for seniors**: Stock launchers bury live TV behind subscription walls, making it hard for seniors to simply watch national and local news channels.
3. **Broken public IPTV playlists**: Copying someone else's M3U playlist often results in buffering across different ISPs/regions and misses local city channels.

**What makes this toolkit different**:
- **100% Reversible & Brick-Safe**: Strictly avoids `pm uninstall` or `/system` modifications. Uses `pm disable-user --user 0` (with safe `appops WAKE_LOCK ignore` + force-stop fallback on non-root Android 6) paired with 1-to-1 rollback scripts.
- **Auto-Geo Local Channel Matching**: Automatically detects your current ISP's province/city via public IP (without logging your IP), filters **HD CCTV + Provincial Satellite TV + Local City/Province Channels**, and runs 100-concurrency real video segment probes to keep only the fastest instant-play stream per channel.
- **Zero-Binary Lightweight Repo**: No bloated APKs or executables in Git. Every recommended open-source TV app is documented with official GitHub Releases links and architecture notes, and missing ADB / `mytv-android` are downloaded automatically on demand.

---

## ✨ Key Features

- **One-Click Live TV Deployment (`Update-Live-TV.bat`)**:
  - Auto-detects LAN subnet and prompts for TV IP on first run or network switch (press Enter to reuse on the same subnet).
  - Checks `mytv-android` against the latest GitHub Release; if missing or outdated, auto-downloads the exact architecture match (`armeabi-v7a` / `arm64-v8a`) and installs/updates it via ADB.
  - Auto-detects user's province/city (overrideable via `-City` / `-Province`), probes public IPv4/IPv6 streams with 100 concurrency (**keeps both IPv4 & IPv6 with IPv6 prioritized first; skips IPv6 automatically when unavailable**), pushes `/sdcard/tvbox/live.m3u` **for `mytv-android` only**, and applies hardware-tiered smooth-first configs via `:10591`.
  - Sets `appStartupScreen = "Live"` by default so `mytv-android` **opens directly into live TV playback** (elder-friendly); pass `-BootLaunch` to also enable auto-launch on TV power-on, or `-KeepDashboard` to keep the dashboard home screen.
- **Universal Non-Root Android TV Helper Apps (`android-apps/`)**:
  - **`TvCleaner.apk` (`com.tvoptimizer.cleaner`)**: Universal non-root background memory cleaner for **Android 5.0+ Smart TVs**. Dynamically protects the active HOME launcher, default IME, enabled accessibility services, and essential system/casting/voice packages across Xiaomi, Hisense, TCL, Skyworth, Google TV, Aerial TV, and LiteCast.
  - **`MytvLiveUpdater.apk` (`com.tvoptimizer.mytvupdater` v2.2)**: Non-root on-TV live playlist updater **for `mytv-android` only**, with **IPv4/IPv6 dual-stack probing (IPv6 prioritized)**, auto province/city detection (optional `/sdcard/tvbox/region.txt` override), top-3 route selection per channel, atomic writes to `/sdcard/tvbox/live.m3u`, and live sync to `mytv-android` (`:10591`).
  - Both APKs are built and signed automatically from source by GitHub Actions and attached to [Releases](https://github.com/MightyNight/Xiaomi-TV-Optimizer/releases/latest) with `SHA256SUMS.txt`.
- **Xiaomi-First Multi-Brand Deep Optimizer (`Manage-Smart-TV.bat`)**:
  - Auto-detects TV brand & Android SDK and loads `profiles/*.json` (Xiaomi/Redmi priority, plus Hisense, TCL, Skyworth, and Generic Android TV fallback).
  - 7-in-1 interactive menu including **One-Click Full Optimization** (auto-installs/updates latest GitHub Releases of Aerial TV + LiteCast + `mytv-android` + `TVBoxOSC` [`java32`/`java64`] + `SmartTube` + optional `FlClash` [Android 7+, per-app proxy for SmartTube only]; disables detected ads/telemetry/bloat reversibly, boosts UI speed, and guards Aerial launcher with brick-safe confirmation) and **100% Factory Rollback**.
  - Preserves HDMI inputs, Bluetooth remote, Settings, Wi-Fi, Voice Assistant, and native casting.
- **Router-Level Ad-Block Lists (`output/ad_domains.txt` & `output/ad_rules.yaml`)**:
  - 41 reverse-engineered Xiaomi TV ad & telemetry domains ready for AdGuard Home, OpenWrt, or Clash/Mihomo.

---

## 📦 Recommended Open-Source TV Apps (Official Links)

No APKs are stored in this repository. Download from official GitHub Releases as needed (see [apks/README.md](apks/README.md) for detailed architecture notes):

| Category | App | Official GitHub Releases | Compatibility & Notes |
| :--- | :--- | :--- | :--- |
| **Ad-Free Launcher** | **Aerial TV** | [pengchujin/aerial-tv](https://github.com/pengchujin/aerial-tv/releases) | Android 5.0+ (`aerial-standard.apk`). Clean large-icon UI ideal for seniors; auto-updated to latest release. |
| **Live TV Player** | **mytv-android** | [mytv-android/mytv-android](https://github.com/mytv-android/mytv-android/releases) | Android 6.0+ (`armeabi-v7a` / `arm64-v8a` `original`). Auto-updated & configured IPv6-first by `Update-Live-TV.bat`. |
| **VOD / Media Hub** | **TVBoxOSC** | [j4Uq/TVBoxOSC](https://github.com/j4Uq/TVBoxOSC/releases) | Android 4.4+ (auto-picks `java32` / `java64`). Replaces `FongMi/TV`; lightweight (~19 MB), optional user-supplied config push. |
| **YouTube TV** | **SmartTube** | [yuliskov/SmartTube](https://github.com/yuliskov/SmartTube/releases) | Android 4.2+ (`armeabi-v7a` / `arm64-v8a`). Ad-free, SponsorBlock, no GMS; disables crashy `UpdateChannelsReceiver` on Android 7+. |
| **Optional VPN Proxy** | **FlClash** | [chen08209/FlClash](https://github.com/chen08209/FlClash/releases) | **Android 7.0+ (SDK 24+)** (`armv7` / `arm64`). Interactive deep-link subscription import (never saved to repo) & guided SmartTube-only proxy. For Android 6, use [sing-box SFA](https://github.com/SagerNet/sing-box/releases) `legacy-android-5`. |
| **Ad-Free Casting** | **LiteCast** | [Jaqennn/LiteCast](https://github.com/Jaqennn/LiteCast/releases) | Android 5.0+. Lightweight ad-free AirPlay & DLNA receiver. |
| **Non-Root TV Cleaner** | **TvCleaner** (this repo) | [Releases](https://github.com/MightyNight/Xiaomi-TV-Optimizer/releases/latest) | Android 5.0+, all TV brands. Dynamically protects launcher/IME/accessibility/casting/voice. |
| **Live Playlist Updater** | **MytvLiveUpdater** (this repo) | [Releases](https://github.com/MightyNight/Xiaomi-TV-Optimizer/releases/latest) | Android 5.0+, dual-stack IPv6-first, `mytv-android` only (direct-to-live). |
| **ADB Tool** | **Platform-Tools** | [Google Official](https://developer.android.com/tools/releases/platform-tools) | Auto-downloaded by scripts to `tools/platform-tools/` if not found on your PC. |

> **External Reference**: For community TV app indexes and TVBox config references, see [youhunwl/TVAPP](https://github.com/youhunwl/TVAPP) (external third-party repository; this repo does not bundle or host any VOD sources).

---

## 🛠️ Prerequisites

- Windows 10/11 with **[Node.js 18+](https://nodejs.org/)**.
- PC and Smart TV connected to the **same LAN** (enabling IPv6 on your router is highly recommended for faster HD live streams).
- **ADB Debugging** enabled in TV Developer Options.

---

## 🚀 Quick Start

```bash
git clone https://github.com/MightyNight/Xiaomi-TV-Optimizer.git
cd Xiaomi-TV-Optimizer
```

1. **Full Deep Optimize & Debloat (All Brands, Xiaomi-First)**: Double-click `Manage-Smart-TV.bat` in the root folder and pick `[1]` for a brand-new or parents' TV.
2. **Deploy / Update Live TV (`mytv-android`, Direct-to-Live by default)**: Double-click `Update-Live-TV.bat` in the root folder (or pass `-City` / `-Province` / `-BootLaunch` / `-KeepDashboard` to `scripts/update-tv-live.ps1`).
3. **Router Ad-Blocking**: Import `output/ad_domains.txt` or `output/ad_rules.yaml` into your router / DNS blocker.

---

## 🔄 Check for Updates

```bash
node scripts/check-update.mjs --force --verbose
node scripts/check-update.mjs --apply
```

Set `DISABLE_UPDATE_CHECK=1` to disable automatic update notifications.

---

## ⚖️ Disclaimer & License

This repository provides open-source automation scripts and public ad-domain blocklists only. It does **not** include or distribute any pirated VOD sources or copyrighted media. Licensed under the [MIT License](LICENSE).
