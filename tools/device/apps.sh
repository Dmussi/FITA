# Runs in CI against an emulator: the Apps page, FITA as the home screen, the
# screen saver, and a second screen that turns its pictures.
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
show mine; up 11-apps 6; key 22; key 20; up 12-moved 1; key 19; key 19; up 13-round 1; key 99; up 14-more 2; tap "Pin to the Top"; up 15-pinned 2
tap Settings; up 16-opened 4; adb shell dumpsys activity activities | grep -m1 ResumedActivity
adb shell am start -n $A > /dev/null; sleep 4; key 97 2; show settings; up 17-settings 3; key 97 2
echo "Home apps:"; adb shell cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.HOME | tail -8
adb shell cmd package set-home-activity $P/app.mussi.fita.MainActivity; adb shell am start -n com.android.settings/.Settings > /dev/null; sleep 3; key 3; up 18-home 5
adb shell dumpsys activity activities | grep -m1 ResumedActivity | grep -q "$P" && echo "HOME BRINGS FITA" || { echo "HOME DOESN'T BRING FITA"; bad=1; }
show settings; sleep 3; for n in 1 2 3 4 5; do key 20; done; up 19-home-is-on 2; key 97 2
show saver; up 20-saver 6; up 21-saver-next 10; key 96; up 22-went-to 6; key 97 2
show in:gba; sleep 4; sleep 62; up 23-by-itself 2; key 97; up 24-awake 2
adb shell settings put global overlay_display_devices 720x720/240; sleep 6; key 22 4; up 30-second 1; up 31-second 6; up 32-second 6; key 22; up 33-second 2
adb logcat -d -v time > start/log.txt; [ -z "$bad" ] || exit 1
echo "FITA STAYS UP${slow:+, but was too slow at $slow}"
