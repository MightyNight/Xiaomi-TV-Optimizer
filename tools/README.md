# ADB 便携工具说明 (`tools/`)

为避免二进制可执行文件占用仓库空间，本目录**不上传 `platform-tools/` 二进制文件**。

## 自动下载（推荐）
直接双击运行 `scripts/Update-Live-TV.bat` 或 `scripts/Manage-Xiaomi-TV.bat`：
- 脚本会优先检查 `tools/platform-tools/adb.exe` 与系统 `PATH`；
- 如果两者均未找到，会自动提示并从 Google 官方一键下载解压便携版 `platform-tools`（约 6 MB）。

## 手动下载
如需离线准备，请访问 Google 官方页面下载 Windows 便携版并解压至 `tools/platform-tools/`：
- 官方页面：https://developer.android.com/tools/releases/platform-tools
- 直链：https://dl.google.com/android/repository/platform-tools-latest-windows.zip
