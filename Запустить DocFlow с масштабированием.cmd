@echo off
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0docker\start-scale.ps1"
pause
