@echo off
setlocal enabledelayedexpansion

echo ========================================
echo   Data Foundry Scheduler Service
echo ========================================
echo.

cd /d %~dp0
if not exist logs mkdir logs



for /f %%i in ('powershell -NoProfile -Command "Get-Date -Format yyyyMMdd-HHmmss"') do set "TS=%%i"

echo [scheduler] Starting at %DATE% %TIME%
echo [scheduler] Working Directory: %CD%
echo [scheduler] Log File: logs\scheduler-%TS%.out.log (output), logs\scheduler-%TS%.err.log (error)
echo [scheduler] URL: http://localhost:8200
echo.
echo [scheduler] Building and starting scheduler service...
echo [scheduler] This may take a few minutes for the first build.
echo.

call mvn -pl data-foundry-scheduler-service -am -DskipTests spring-boot:run 1>> logs\scheduler-%TS%.out.log 2>> logs\scheduler-%TS%.err.log

pause
