@echo off
setlocal EnableDelayedExpansion

set "MAVEN_CMD="
for /f "delims=" %%i in ('powershell -NoProfile -Command "Get-ChildItem \"$env:USERPROFILE\.m2\wrapper\dists\" -Recurse -Filter mvn.cmd -ErrorAction SilentlyContinue | Sort-Object FullName -Descending | Select-Object -First 1 -ExpandProperty FullName"') do set "MAVEN_CMD=%%i"

if defined MAVEN_CMD (
  "%MAVEN_CMD%" %*
  exit /b %ERRORLEVEL%
)

where mvn >nul 2>nul
if %ERRORLEVEL% EQU 0 (
  mvn %*
  exit /b %ERRORLEVEL%
)

echo Maven not found. Please install Maven 3.9+ or place it in ~/.m2/wrapper/dists.
exit /b 1
