# Installs the preview on an emulator and looks whether it stays up.
P=app.mussi.fita.launcher.next
mkdir -p start
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb logcat -c
adb shell am start -W -n $P/app.mussi.fita.MainActivity
sleep 12
adb exec-out screencap -p > start/1-first.png
adb shell input keyevent 3; sleep 3
adb shell am start -W -n $P/app.mussi.fita.MainActivity; sleep 8
adb exec-out screencap -p > start/2-again.png
adb logcat -d -v time > start/log.txt
adb logcat -d -b crash > start/crash.txt
echo "=== crash ==="; head -60 start/crash.txt
if [ -s start/crash.txt ] || [ -z "$(adb shell pidof $P)" ]; then echo "FITA CLOSED"; exit 1; fi
echo "FITA STAYS UP"
