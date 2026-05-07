@echo off
setlocal enabledelayedexpansion

echo ========================================
echo   Data Foundry Backend Service
echo ========================================
echo.


echo [backend] Starting at %DATE% %TIME%
echo [backend] Working Directory: %CD%
echo [backend] Log File: logs\backend-%TS%.out.log (output), logs\backend-%TS%.err.log (error)
echo [backend] URL: http://localhost:8000
echo [backend] Database Auto Migrate: %DATAFOUNDRY_DB_AUTO_MIGRATE%
echo.
echo [backend] Building and starting backend service...
echo [backend] This may take a few minutes for the first build.
echo.

call mvn -pl data-foundry-backend-service -am -DskipTests spring-boot:run 1>> logs\backend-%TS%.out.log 2>> logs\backend-%TS%.err.log

pause
