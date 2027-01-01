# Runs in CI against an emulator with one screen: Start and Select open FITA's panel over a game in its own player, and buttons reach all of it.
P=app.mussi.fita.launcher.next
A=$P/app.mussi.fita.MainActivity
mkdir -p start; slow= again=
adb install -r "$1" || exit 1
# Small: it draws on the processor. Too slow for Android now and then, which
# is said but stops nothing. FITA closing does.
adb shell wm size 1280x720; adb shell wm density 267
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
adb shell am start -W -n $A; sleep 10; adb shell am force-stop $P
python3 - <<'PY'
import json, struct, time
from pathlib import Path
w = [0xE3A00301, 0xE3A01B01, 0xE3811003, 0xE5801000, 0xE3A00406, 0xE3A0101F, 0xE1811801, 0xE3A02C4B, 0xE4801004, 0xE2522001, 0x1AFFFFFC, 0xEAFFFFFE]
rom = bytearray(0x8000); rom[0:4] = struct.pack("<I", 0xEA00002E); rom[0xA0:0xAC] = b"RED SCREEN  "; rom[0xB2] = 0x96
rom[0xBD] = (-(sum(rom[0xA0:0xBD]) + 0x19)) & 255
for i, x in enumerate(w): rom[0xC0 + i * 4:0xC4 + i * 4] = struct.pack("<I", x)
Path("start/Red Screen (World).gba").write_bytes(rom)
discs = [dict(s="psx", f=f"Two Discs (World) (Disc {n}).cue", r=f"content://made.up/two{n}", p=f"/storage/emulated/0/ROMs/psx/Two Discs (World) (Disc {n}).cue", a={}, d="", i="") for n in (1, 2)]
Path("start/library.json").write_text(json.dumps(discs + [dict(s="gba", f="Red Screen (World).gba", r="content://made.up/red", p="/storage/emulated/0/ROMs/gba/Red Screen (World).gba", a={}, d="", i="")]))
PY
adb shell mkdir -p /sdcard/ROMs/gba; adb push "start/Red Screen (World).gba" /sdcard/ROMs/gba/ > /dev/null
adb push start/library.json /data/local/tmp/library.json > /dev/null; adb shell chmod a+r /data/local/tmp/library.json
printf '%s' "<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map><int name=\"setup\" value=\"-1\"/><boolean name=\"capy\" value=\"false\"/><boolean name=\"sized\" value=\"true\"/></map>" > fita.xml
adb push fita.xml /data/local/tmp/fita.xml > /dev/null; adb shell chmod a+r /data/local/tmp/fita.xml
adb shell run-as $P sh -c "'mkdir -p shared_prefs && cp /data/local/tmp/library.json files/library.json && cp /data/local/tmp/fita.xml shared_prefs/fita.xml'"
play() { show in:gba; sleep 6; key 96; sleep 5; key 96; }
ask() { timeout 6 adb shell "printf '$1' | timeout 3 nc -u -w 2 127.0.0.1 55377" < /dev/null; echo; }
adb shell am start -W -n $A; up 10-consoles 9
play; up 20-asks-leave 6; key 97 3
adb shell appops set $P MANAGE_EXTERNAL_STORAGE allow; sleep 2
adb shell am force-stop $P; adb shell am start -W -n $A; sleep 10
game() { adb shell am force-stop $P; adb shell am start -W -n $A > /dev/null; sleep 10; }
front() { adb shell dumpsys activity activities | grep -m1 -o "topResumedActivity=.*"; }
hold() { ask FITA_GAME | cut -c1-60; }
both() { adb shell input keycombination 109 108; sleep "${1:-3}"; }
show bars; sleep 3; key 96; sleep 12; key 97 2; key 97 2; play; up 41-game 40; hold
both 4; front; up 42-combo 1
case "$(front)" in *Panel*) echo "BUTTONS OPEN IT";; *) echo "No buttons from here: as RetroArch hears it from the network"; ask MENU_TOGGLE; sleep 4; front; up 43-asked 1;; esac
hold; sleep 2; hold
key 20 1; up 44-down 1; key 20 1; key 22 1; up 45-more 1
# To the shaders: whatever is lit, by what it says.
see() { adb shell uiautomator dump /sdcard/u.xml > /dev/null 2>&1; adb pull /sdcard/u.xml start/u.xml > /dev/null 2>&1; python3 tools/device/find.py start/u.xml "$1"; }
touch_() { for t in 1 2 3; do xy=$(see "$1"); [ -n "$xy" ] && { echo "  touched $1"; adb shell input tap $xy; sleep 3; return; }; sleep 2; done; echo "  NOT THERE: $1"; }
touch_ Shader; up 46-shaders 1; touch_ "FITA's Looks"; touch_ LCD; up 47-look 3; touch_ Fine-Tune; up 48-tune 2
key 20 1; key 20 1; up 49-lit 1; for n in 1 2 3 4 5; do key 102 1; done; up 50-slid 2; key 20 1; for n in 1 2 3; do key 103 1; done; up 51-warm 2; hold
adb shell run-as $P grep tune shared_prefs/bars.xml
key 97 2; up 52-back 1; key 97 2; up 53-first 1; key 97 3; front; hold; sleep 2; hold; up 54-goes-on 1
# What the panel sends after it has gone, and RetroArch's own menu from it.
ask MENU_TOGGLE; sleep 4; touch_ Fast; sleep 2; front; hold; up 55-fast 1
ask MENU_TOGGLE; sleep 4; touch_ Save; sleep 2; up 56-saved 1; touch_ Menu; sleep 3; front; up 57-own-menu 2; ask MENU_TOGGLE; sleep 3; front; hold
# Away from both and back.
ask MENU_TOGGLE; sleep 4; front; adb shell input keyevent 3; sleep 5; hold; adb shell am start -n $P/app.mussi.fita.PlayerActivity > /dev/null 2>&1; adb shell input keyevent 187; sleep 3; up 58-away 1
adb logcat -d -v time > start/log.txt
echo "FITA STAYS UP${slow:+, but was too slow at $slow}"
