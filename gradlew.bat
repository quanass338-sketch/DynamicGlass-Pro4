@echo off
setlocal
rem DYNAMICGLASS_BOOTSTRAP: creates the official Gradle Wrapper on first use.
set "GRADLE_VERSION=8.13"
set "DIST_NAME=gradle-%GRADLE_VERSION%-bin"
set "DIST_URL=https://services.gradle.org/distributions/%DIST_NAME%.zip"
set "DIST_SHA256=20f1b1176237254a6fc204d8434196fa11a4cfb387567519c61556e8710aed78"
set "SCRIPT_DIR=%~dp0"
if "%GRADLE_USER_HOME%"=="" set "GRADLE_USER_HOME=%USERPROFILE%\.gradle"
set "DIST_DIR=%GRADLE_USER_HOME%\wrapper\dists\%DIST_NAME%\dynamicglass"
set "GRADLE_HOME=%DIST_DIR%\gradle-%GRADLE_VERSION%"
set "GRADLE_BOOTSTRAP_DIR=%DIST_DIR%"

if not exist "%GRADLE_HOME%\bin\gradle.bat" (
    powershell -NoProfile -ExecutionPolicy Bypass -Command "$ErrorActionPreference='Stop'; $zip=Join-Path $env:TEMP 'gradle-8.13-bin.zip'; Invoke-WebRequest -Uri '%DIST_URL%' -OutFile $zip; $actual=(Get-FileHash $zip -Algorithm SHA256).Hash.ToLowerInvariant(); if ($actual -ne '%DIST_SHA256%') { Remove-Item $zip -Force; throw 'Gradle distribution checksum mismatch.' }; if (Test-Path $env:GRADLE_BOOTSTRAP_DIR) { Remove-Item $env:GRADLE_BOOTSTRAP_DIR -Recurse -Force }; New-Item -ItemType Directory -Path $env:GRADLE_BOOTSTRAP_DIR -Force | Out-Null; Expand-Archive -LiteralPath $zip -DestinationPath $env:GRADLE_BOOTSTRAP_DIR -Force; Remove-Item $zip -Force"
    if errorlevel 1 exit /b %ERRORLEVEL%
)

if not exist "%SCRIPT_DIR%gradle\wrapper\gradle-wrapper.jar" goto generate
findstr /C:"DYNAMICGLASS_BOOTSTRAP" "%~f0" >nul
if not errorlevel 1 goto generate
goto run

:generate
call "%GRADLE_HOME%\bin\gradle.bat" -p "%SCRIPT_DIR%" wrapper --gradle-version "%GRADLE_VERSION%" --distribution-type bin --gradle-distribution-sha256-sum "%DIST_SHA256%"
if errorlevel 1 exit /b %ERRORLEVEL%

:run
findstr /C:"DYNAMICGLASS_BOOTSTRAP" "%~f0" >nul
if not errorlevel 1 (
    call "%GRADLE_HOME%\bin\gradle.bat" -p "%SCRIPT_DIR%" %*
) else (
    call "%SCRIPT_DIR%gradlew.bat" %*
)
exit /b %ERRORLEVEL%
