@echo off
setlocal enabledelayedexpansion
title Check FITA
cd /d "%~dp0"
rem Finds adb, installs the newest FITA-debug.zip from Downloads if you say so,
rem takes a fixed tour of FITA Next on the handheld and saves pictures, a video
rem and FITA's own log in the "check" folder here. It starts no game and
rem changes no settings.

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

set "ZIP="
for /f "delims=" %%F in ('dir /b /o-d "%USERPROFILE%\Downloads\FITA-debug*.zip" 2^>nul') do if not defined ZIP set "ZIP=%%F"
if defined ZIP (
  choice /m "Install !ZIP! first"
  if not errorlevel 2 (
    if exist "%TEMP%\fita-apk" rd /s /q "%TEMP%\fita-apk"
    mkdir "%TEMP%\fita-apk"
    tar -xf "%USERPROFILE%\Downloads\!ZIP!" -C "%TEMP%\fita-apk"
    set "APK="
    for %%A in ("%TEMP%\fita-apk\*.apk") do set "APK=%%A"
    if not defined APK (
      echo There is no app inside !ZIP!. Download it again.
      goto end
    )
    "%ADB%" install -r "!APK!"
    if errorlevel 1 (
      echo.
      echo It did not install over the FITA Next that is there now. That happens
      echo once, because earlier previews were signed differently.
      choice /m "Remove the old FITA Next and install the new one? You choose its folders again"
      if errorlevel 2 goto end
      "%ADB%" uninstall app.mussi.fita.launcher.next
      "%ADB%" install "!APK!"
      if errorlevel 1 (
        echo It still did not install. Send Claude a photo of this window.
        goto end
      )
    )
    echo.
    echo Installed. If FITA has no games yet, choose your ROMs folder on the
    echo handheld now, wait until your consoles show, then come back here.
    pause
  )
)

echo.
echo Version on the handheld:
"%ADB%" shell "dumpsys package app.mussi.fita.launcher.next | grep -m1 versionName"
echo Touring FITA. Leave the handheld alone for about a minute.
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
