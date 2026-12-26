# Runs in CI against an emulator, whose processor does the graphics too: how
# many frames each level of Graphics manages, and how it looks.
P=app.mussi.fita.launcher.next
A=$P/app.mussi.fita.MainActivity
mkdir -p start
adb install -r "$1" || exit 1
adb shell wm size 720x960; adb shell wm density 320
adb shell settings put global hide_error_dialogs 1; adb shell settings put secure immersive_mode_confirmations confirmed
adb shell am start -W -n $A; sleep 12; adb shell am force-stop $P
python3 tools/device/library.py start/library || exit 1
adb push start/library /data/local/tmp/ > /dev/null
echo "<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map><int name=\"setup\" value=\"-1\"/><boolean name=\"sized\" value=\"true\"/></map>" > start/library/fita.xml
for e in FULL LIGHT LIGHTEST AUTO; do echo "<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map>$([ $e = AUTO ] || echo "<string name=\"wanted\">$e</string>")</map>" > start/library/$e.xml; done
adb push start/library /data/local/tmp/ > /dev/null; adb shell chmod -R a+rX /data/local/tmp/library
adb shell run-as $P sh -c "'mkdir -p files/made shared_prefs && cp /data/local/tmp/library/*.jpg files/made/ && cp /data/local/tmp/library/library.json files/library.json && cp /data/local/tmp/library/fita.xml shared_prefs/fita.xml'"
for e in FULL LIGHT LIGHTEST AUTO; do
  adb shell am force-stop $P; adb shell run-as $P cp /data/local/tmp/library/$e.xml shared_prefs/speed.xml
  adb logcat -c; adb shell am start -W -n $A > /dev/null; sleep 14
  adb exec-out screencap -p > start/$e-1-room.png
  for i in $(seq 1 14); do adb shell input keyevent 22; adb shell input keyevent 21; done
  adb shell input keyevent 96; sleep 8; adb exec-out screencap -p > start/$e-2-shelf.png
  for k in $(seq 1 12); do adb shell input keyevent 22 22; adb shell input keyevent 21 21; done
  adb shell input keyevent 96; sleep 5; adb exec-out screencap -p > start/$e-3-open.png
  echo "== $e"; adb logcat -d | grep "fps\|Shader:\|FATAL" | cut -c1-160; adb shell dumpsys meminfo $P | grep "TOTAL PSS\|Graphics:\|EGL\|GL mtrack\|Native Heap:"
done
adb logcat -d -b crash | grep -q "$P" && { echo "FITA CLOSED"; adb logcat -d -b crash | cut -c1-240 | head -40; exit 1; } || echo "FITA STAYS UP"
