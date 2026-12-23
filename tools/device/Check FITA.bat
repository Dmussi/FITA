@echo off
setlocal enabledelayedexpansion
title Check FITA
cd /d "%~dp0"
rem Finds adb, gets and installs the newest FITA Next if you say so,
rem takes a fixed tour of FITA Next on the handheld and saves pictures, a video
rem and FITA's own log in the "check" folder here. It starts no game. It looks
rem at the rooms and puts yours back, and gives Cappy a melon.

set "ADB="
where adb >nul 2>nul && set "ADB=adb"
if not defined ADB if exist "%~dp0platform-tools\adb.exe" set "ADB=%~dp0platform-tools\adb.exe"
if not defined ADB if exist "%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe" set "ADB=%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe"
if not defined ADB (
  echo adb was not found. In a Command Prompt, run:
  echo     winget install Google.PlatformTools
  echo then open this file again.
  goto end
)

"%ADB%" start-server >nul 2>nul
"%ADB%" get-state >nul 2>nul
if errorlevel 1 (
  echo No handheld found, or more than one device is connected.
  echo Connect only the handheld by USB, turn on USB debugging, and accept
  echo the question on its screen. Then open this file again.
  goto end
)

choice /m "Get the newest FITA Next and install it first"
if errorlevel 2 goto tour
set "APK=%TEMP%\FITA-next.apk"
if exist "%APK%" del /q "%APK%"
echo Downloading...
curl.exe -fL --retry 2 -o "%APK%" https://github.com/Dmussi/FITA/releases/download/next/FITA-next.apk
if errorlevel 1 (
  echo It did not download. Is there internet? Try again in a minute.
  goto end
)
"%ADB%" install -r "%APK%"
if errorlevel 1 (
  echo It did not install. Send Claude a photo of this window.
  goto end
)
del /q "%APK%"
echo.
echo Installed. If FITA has no games yet, choose your ROMs folder on the
echo handheld now, wait until your consoles show, then come back here.
pause

:tour
echo.
echo Version on the handheld:
"%ADB%" shell "dumpsys package app.mussi.fita.launcher.next | grep -m1 versionName"
echo Touring FITA. Leave the handheld alone for about four minutes.
"%ADB%" shell mkdir -p /data/local/tmp/fita-check
"%ADB%" push "%~dp0fita-check.sh" /data/local/tmp/fita-check/tour.sh >nul
"%ADB%" shell sh /data/local/tmp/fita-check/tour.sh
if exist "%~dp0check" rd /s /q "%~dp0check"
"%ADB%" pull /data/local/tmp/fita-check/out "%~dp0check" >nul
"%ADB%" shell rm -rf /data/local/tmp/fita-check
echo.
echo Saved in: %~dp0check
echo Tell Claude it is ready.
:end
echo.
pause
