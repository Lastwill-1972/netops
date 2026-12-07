@echo off
cd /d %~dp0
where pwsh >nul 2>nul && (pwsh -NoProfile -ExecutionPolicy Bypass -File "%~dp0start.ps1" %*) || (powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0start.ps1" %*)
if errorlevel 1 pause
