@echo off
setlocal enabledelayedexpansion

echo ========================================
echo   Data Foundry Agent Service
echo ========================================
echo.

cd /d %~dp0
if not exist logs mkdir logs


for /f %%i in ('powershell -NoProfile -Command "Get-Date -Format yyyyMMdd-HHmmss"') do set "TS=%%i"

echo [agent] Starting at %DATE% %TIME%
echo [agent] Working Directory: %CD%
echo [agent] Log File: logs\agent-%TS%.out.log (output), logs\agent-%TS%.err.log (error)
echo [agent] URL: http://localhost:8100
echo.
echo [agent] Building and starting agent service...
echo [agent] This may take a few minutes for the first build.
echo.

call mvn -pl data-foundry-agent-service -am -DskipTests spring-boot:run 1>> logs\agent-%TS%.out.log 2>> logs\agent-%TS%.err.log

pause
