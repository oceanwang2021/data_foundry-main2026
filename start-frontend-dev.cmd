@echo off
setlocal

echo ========================================
echo   Data Foundry Frontend Service
echo ========================================
echo.

cd /d %~dp0data-foundry-frontend
if errorlevel 1 (
    echo [frontend] Failed to enter frontend directory.
    pause
    exit /b 1
)

set "PATH=C:\Program Files\nodejs;%PATH%"
set "NODE_OPTIONS=--max-old-space-size=4096"

echo [frontend] Starting on Windows...
echo [frontend] Directory: %CD%
echo [frontend] URL: http://127.0.0.1:3000
echo.
echo [frontend] Starting development server...
echo.

npm.cmd run dev

pause
