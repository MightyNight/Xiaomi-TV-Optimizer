@echo off
chcp 65001 >nul
setlocal
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\update-tv-live.ps1" %*
if errorlevel 1 goto :fail
echo.
pause
exit /b 0

:fail
echo.
echo [ERROR] Script exited with an error. Please check the output above.
pause
exit /b 1
