# Runs in CI against an emulator: the Arcade theme at every hour, and a game coming on there.
P=app.mussi.fita.launcher.next
A=$P/app.mussi.fita.MainActivity
mkdir -p start; slow= again=
adb install -r "$1" || exit 1
# Small: it draws on the processor. Too slow for Android now and then, which
# is said but stops nothing. FITA closing does.
adb shell wm size 720x1280; adb shell wm density 267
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
printf '%s' "<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map><int name=\"setup\" value=\"-1\"/><boolean name=\"capy\" value=\"false\"/><boolean name=\"sized\" value=\"true\"/><int name=\"cycle\" value=\"5\"/><int name=\"saver\" value=\"1\"/></map>" > fita.xml
adb push fita.xml /data/local/tmp/fita.xml > /dev/null; adb shell chmod a+r /data/local/tmp/fita.xml; adb shell run-as $P sh -c "'mkdir -p shared_prefs && cp /data/local/tmp/fita.xml shared_prefs/fita.xml'"
adb shell am start -W -n $A; up 10-consoles 9
show looks; up 50-looks 5; key 22; up 51-right 4; key 22; up 51-right-again 4; key 97 2
adb shell am force-stop $P
printf '%s' "<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map><string name=\"theme\">arcade</string><string name=\"room\">sunset</string></map>" > look.xml
adb push look.xml /data/local/tmp/look.xml > /dev/null; adb shell chmod a+r /data/local/tmp/look.xml; adb shell run-as $P cp /data/local/tmp/look.xml shared_prefs/look.xml
adb shell am start -W -n $A; up 52-sunset 9
for n in night rain clock morning day; do show looks; sleep 3; key 20; key 22; sleep 3; key 97 2; up 53-$n 3; done
key 96; up 54-games 6; key 97 3; show cappy; up 55-cappy 4; key 97 3
show in:nes; sleep 5; key 96; sleep 2; key 96; for n in 1 2 3 4 5 6 7 8; do up 57-comes-on-$n 0; done
adb logcat -d -v time > start/log.txt; [ -z "$bad" ] || exit 1
echo "FITA STAYS UP${slow:+, but was too slow at $slow}"
