# Runs in CI against an emulator: Device to Device meets another Syncthing on
# this machine (tools/device/peer.py), pairs with it, and saves go both ways.
P=app.mussi.fita.launcher.next
A=$P/app.mussi.fita.MainActivity
S=/sdcard/AGames/saves
mkdir -p start
adb install -r "$1" || exit 1
adb shell wm size 720x1280; adb shell wm density 267
adb shell settings put global hide_error_dialogs 1
adb shell settings put secure immersive_mode_confirmations confirmed
adb shell appops set $P MANAGE_EXTERNAL_STORAGE allow
adb logcat -c; adb logcat -b crash -c
up() { sleep "${2:-3}"; adb exec-out screencap -p > "start/$1.png"; echo "  $1"; if adb logcat -d -b crash | grep -q "$P"; then echo "FITA CLOSED at $1"; adb logcat -d -b crash | cut -c1-240 | head -60; exit 1; fi; }
key() { adb shell input keyevent "$1"; sleep "${2:-1}"; }
show() { adb shell am start -n $A --es show "$1" > /dev/null; }
adb shell am start -W -n $A; sleep 10; adb shell am force-stop $P
python3 tools/device/library.py start/library || exit 1
adb push start/library /data/local/tmp/ > /dev/null; adb shell chmod -R a+rX /data/local/tmp/library
printf '%s' "<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map><string name=\"folders\">[&quot;content://com.android.externalstorage.documents/tree/primary%3AAGames%2Fsaves&quot;]</string></map>" > saves.xml
# The first-start guide done, and Cappy resting: while anything moves, uiautomator can't read the screen.
printf '%s' "<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map><int name=\"setup\" value=\"-1\"/><boolean name=\"capy\" value=\"false\"/><boolean name=\"sized\" value=\"true\"/></map>" > fita.xml
adb push saves.xml /data/local/tmp/library/ > /dev/null; adb push fita.xml /data/local/tmp/library/ > /dev/null; adb shell chmod a+r /data/local/tmp/library/saves.xml /data/local/tmp/library/fita.xml
adb shell run-as $P sh -c "'mkdir -p files/made shared_prefs && cp /data/local/tmp/library/*.jpg files/made/ && cp /data/local/tmp/library/library.json files/library.json && cp /data/local/tmp/library/saves.xml shared_prefs/saves.xml && cp /data/local/tmp/library/fita.xml shared_prefs/fita.xml'"
adb shell "mkdir -p $S; echo from-fita > $S/Mine.srm"
adb shell am start -W -n $A; sleep 9
# Touches what says $1, as soon as it is there.
tap() {
  for t in $(seq 1 ${2:-15}); do
    adb shell uiautomator dump /sdcard/u.xml > /dev/null 2>&1 && adb pull /sdcard/u.xml start/u.xml > /dev/null 2>&1; xy=$(python3 tools/device/find.py start/u.xml "$1")
    [ -n "$xy" ] && { echo "  touched $1"; adb shell input tap $xy; sleep 2; return; }; sleep 2
  done; echo "  NOT THERE: $1"; adb exec-out screencap -p > "start/8x-missing-$(echo $1 | tr -dc A-Za-z).png"
}
show pair; up 70-offer 5; tap "Turn It On"; up 71-first 20
C=/data/user/0/$P/no_backup/syncthing/config.xml
echo "On this network only:"; adb shell run-as $P grep -E "globalAnnounceEnabled\|relaysEnabled\|natEnabled\|localAnnounceEnabled\|crashReportingEnabled" $C
adb shell run-as $P grep -E "globalAnnounceEnabled.true\|relaysEnabled.true\|natEnabled.true" $C && { echo "IT WOULD SPEAK TO SERVERS"; bad=1; }
lib=$(adb shell pm path $P | sed 's/package://; s#/base.apk##' | tr -d '\r')/lib/x86_64/libsyncthing.so
id=$(adb shell run-as $P sh -c "'HOME=. STHOMEDIR=/data/user/0/$P/no_backup/syncthing $lib device-id'" | tr -d '\r'); echo "FITA is $id"
tap "+  Pair a Device"; up 72-looking 2
adb forward tcp:22070 tcp:22070
python3 tools/device/peer.py "$id" & peer=$!
tap "My PC Is Waiting" 30; up 73-paired 7
tap "My PC Shares My saves" 45; up 74-offer 1; tap "Choose the Folder"; up 75-picker 4
tap AGames 4; tap saves 4; tap "USE THIS FOLDER" 5; tap ALLOW 5; up 76-added 25
adb shell "echo changed-in-a-game > $S/Mine.srm"; sleep 30; echo "After a change:"; cat /tmp/peer/saves/Mine.srm
tap "My saves"; up 77-folder 2; key 97 3; tap "My PC"; up 78-device 2; key 97 3; tap "Also Away From Home"; up 79-away 2
adb shell run-as $P cat no_backup/syncthing/log.txt | tail -20
adb logcat -d -v time > start/log.txt; kill $peer; [ -z "$bad" ] || exit 1
grep -q changed-in-a-game /tmp/peer/saves/Mine.srm && adb shell cat $S/FromPC.srm | grep -q from-pc && echo "SAVES GO BOTH WAYS" || { echo "SAVES DON'T GO BOTH WAYS"; exit 1; }
