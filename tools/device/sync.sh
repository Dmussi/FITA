# Runs in CI against an emulator: FITA's own Syncthing meets another one on
# this machine (tools/device/peer.py), says yes in its menu, and saves go both ways.
P=app.mussi.fita.launcher.next
A=$P/app.mussi.fita.MainActivity
S=/sdcard/RetroArch/saves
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
printf '%s' "<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map><string name=\"folders\">[&quot;content://com.android.externalstorage.documents/tree/primary%3ARetroArch%2Fsaves&quot;]</string></map>" > saves.xml
adb push saves.xml /data/local/tmp/library/ > /dev/null; adb shell chmod a+r /data/local/tmp/library/saves.xml
adb shell run-as $P sh -c "'mkdir -p files/made shared_prefs && cp /data/local/tmp/library/*.jpg files/made/ && cp /data/local/tmp/library/library.json files/library.json && cp /data/local/tmp/library/saves.xml shared_prefs/saves.xml'"
adb shell "mkdir -p $S; echo from-fita > $S/Mine.srm"
adb shell am start -W -n $A; sleep 9
show sync; up 70-offer 3; key 96; up 71-first 25
lib=$(adb shell pm path $P | sed 's/package://; s#/base.apk##' | tr -d '\r')/lib/x86_64/libsyncthing.so
id=$(adb shell run-as $P sh -c "'HOME=. STHOMEDIR=/data/user/0/$P/no_backup/syncthing $lib device-id'" | tr -d '\r'); echo "FITA is $id"
adb forward tcp:22070 tcp:22070
python3 tools/device/peer.py "$id" & peer=$!
up 72-asks 35; key 96; up 73-connect 2; key 96; up 74-connected 30
adb shell "ls -la $S; cat $S/FromPC.srm"; echo "The other one has:"; ls -la /tmp/peer/saves; cat /tmp/peer/saves/Mine.srm
adb shell "echo changed-in-a-game > $S/Mine.srm"; sleep 30; echo "After a change:"; cat /tmp/peer/saves/Mine.srm
up 75-later 1; key 96; up 76-device 2; key 97; show sync; up 77-again 4
key 20; key 96; up 78-connect-page 4; key 20; key 96; up 79-maybe-code 4; key 97; key 97
adb shell ps -A | grep -i syncthing; adb shell dumpsys activity services $P | grep -i "SyncService\|isForeground" | head -5
echo "Turned off:"; adb shell am force-stop $P; sleep 3; adb shell ps -A | grep -i syncthing || echo "nothing left"
adb shell am start -W -n $A > /dev/null; sleep 25; echo "Opened again:"; adb shell ps -A | grep -i syncthing; show sync; up 80-opened-again 6
adb shell run-as $P cat no_backup/syncthing/log.txt | tail -20
adb logcat -d -v time > start/log.txt; kill $peer
grep -q changed-in-a-game /tmp/peer/saves/Mine.srm && adb shell cat $S/FromPC.srm | grep -q from-pc && echo "SAVES GO BOTH WAYS" || { echo "SAVES DON'T GO BOTH WAYS"; exit 1; }
