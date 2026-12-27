# Runs in CI against an emulator: pictures to show FITA with, large and with everything drawn.
P=app.mussi.fita.launcher.next
A=$P/app.mussi.fita.MainActivity
mkdir -p start; slow= again=
adb install -r "$1" || exit 1
# Small: it draws on the processor. Too slow for Android now and then, which
# is said but stops nothing. FITA closing does.
adb shell wm size 1080x2028; adb shell wm density 400
# Without internet there is no newer FITA to tell of.
adb shell svc wifi disable; adb shell svc data disable; sleep 3
adb shell settings put global hide_error_dialogs 1
adb shell settings put secure immersive_mode_confirmations confirmed
adb logcat -c; adb logcat -b crash -c
up() {
  sleep "${2:-3}"; adb exec-out screencap -p > "start/$1.png"
  # Android ends an app that is slow to answer here, as no one can say "wait".
  # That is this machine's doing, twice at most: FITA is opened again.
  if [ -z "$(adb shell pidof $P)" ] && ! adb logcat -d -b crash | grep -q "$P" && adb logcat -d -b system -b main | grep -q "ANR in $P" && [ "${#again}" -lt 2 ]; then
    again="$again."; slow="${slow:-$1}"; echo "ENDED FOR BEING SLOW at $1, opened again"; adb logcat -b main -b system -c
    adb shell am start -W -n $A > /dev/null; sleep 12; adb exec-out screencap -p > "start/$1.png"
  fi
  if [ -z "$(adb shell pidof $P)" ] || adb logcat -d -b crash | grep -q "$P"; then
    echo "FITA CLOSED at $1"; adb logcat -d -b crash | grep -v "^--" | cut -c1-240 | head -60; adb logcat -d -v time > start/log.txt; exit 1
  fi
  if [ -z "$slow" ] && adb logcat -d -b system -b main | grep -q "ANR in $P"; then
    slow="$1"; echo "FITA STOPPED ANSWERING at $1"
    adb logcat -d -b system -b main -v brief | grep -A14 "ANR in $P" | cut -c1-200 | head -30
    # What the main thread was doing.
    adb shell su 0 sh -c "'cat /data/anr/*'" 2>/dev/null | grep -A45 '"main" prio' | head -60
  fi
  echo "  $1"
}
key() { adb shell input keyevent "$1"; sleep "${2:-1}"; }
show() { adb shell am start -n $A --es show "$1" > /dev/null; }
tap() {
  for t in 1 2 3 4 5 6; do
    adb shell uiautomator dump /sdcard/u.xml > /dev/null 2>&1 && adb pull /sdcard/u.xml start/u.xml > /dev/null 2>&1; xy=$(python3 tools/device/find.py start/u.xml "$1")
    [ -n "$xy" ] && { echo "  touched $1"; adb shell input tap $xy; sleep 2; return; }; sleep 2
  done; echo "  NOT THERE: $1"
}
adb shell am start -W -n $A; sleep 10
# Then with games: made up, so nothing here belongs to anyone.
adb shell am force-stop $P
python3 tools/device/library.py start/library || exit 1
adb push start/library /data/local/tmp/ > /dev/null; adb shell chmod -R a+rX /data/local/tmp/library
adb shell run-as $P sh -c "'mkdir -p files/made && cp /data/local/tmp/library/*.jpg files/made/ && cp /data/local/tmp/library/library.json files/library.json && cp /data/local/tmp/library/plays.json files/plays.json && cp /data/local/tmp/library/collections.json files/collections.json'"
printf '%s' "<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map><int name=\"setup\" value=\"-1\"/><boolean name=\"capy\" value=\"true\"/><boolean name=\"sized\" value=\"true\"/><string name=\"sign name\">Diego</string><int name=\"cycle\" value=\"5\"/><int name=\"saver\" value=\"1\"/></map>" > fita.xml
adb push fita.xml /data/local/tmp/fita.xml > /dev/null; adb shell chmod a+r /data/local/tmp/fita.xml; adb shell run-as $P sh -c "'mkdir -p shared_prefs && cp /data/local/tmp/fita.xml shared_prefs/fita.xml'"
printf '%s' "<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map><string name=\"wanted\">FULL</string></map>" > speed.xml
adb push speed.xml /data/local/tmp/speed.xml > /dev/null; adb shell chmod a+r /data/local/tmp/speed.xml; adb shell run-as $P cp /data/local/tmp/speed.xml shared_prefs/speed.xml
# The theme, the hour, and how many consoles along.
for x in "bedroom night 0" "arcade night 2" "beach sunset 3" "video rain 4" "space rain 5" "winter rain 6" "beach day 1"; do
  set -- $x; adb shell am force-stop $P
  printf '%s' "<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map><string name=\"theme\">$1</string><string name=\"room\">$2</string></map>" > look.xml
  adb push look.xml /data/local/tmp/look.xml > /dev/null; adb shell chmod a+r /data/local/tmp/look.xml; adb shell run-as $P cp /data/local/tmp/look.xml shared_prefs/look.xml
  adb shell am start -W -n $A; sleep 10; n=$3; while [ $n -gt 0 ]; do key 22 2; n=$((n-1)); done; up 70-$1-$2 6
  case $1-$2 in
    beach-day) show in:gba; sleep 9; key 22 3; up 71-shelf 5; key 96; up 72-open 7;;
    video-rain|arcade-night) show in:nes; sleep 9; key 96 7; key 96 0; for n in 1 2 3 4 5 6 7 8 9; do up 73-$1-on-$n .3; done;;
  esac
done
key 97 3; key 97 3; show sign; up 80-sign 12; key 103; up 81-sign-aside 3; key 100 6; up 82-saved 0; key 97 2; key 108 3; up 83-menu 1
adb shell content query --uri content://media/external/images/media --projection _display_name:_size:relative_path | tail -2; adb logcat -d -v time > start/log.txt; [ -z "$bad" ] || exit 1
echo "FITA STAYS UP${slow:+, but was too slow at $slow}"
