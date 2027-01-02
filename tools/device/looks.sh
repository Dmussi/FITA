# Runs in CI against an emulator with one screen: the looks over a game in FITA's own player.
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
w = [0xE3A00301, 0xE3A01B01, 0xE3811003, 0xE5801000, 0xE3A00406, 0xE3A0101F, 0xE1811801, 0xE3A02C4B, 0xE1A01122, 0xE1811801, 0xE4801004, 0xE2522001, 0x1AFFFFFA, 0xEAFFFFFE]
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
# RetroArch says what it does with a shader.
show in:gba; sleep 6; key 96; sleep 5; key 96; sleep 30; ask QUIT; ask QUIT; ask QUIT; sleep 3; adb shell am force-stop $P
CFG=/sdcard/Android/data/$P/files/player.cfg; adb shell "grep -E 'video_driver|log_verb' $CFG"; adb shell "sed -i '/log_verbosity/d;/libretro_log_level/d' $CFG; echo 'log_verbosity = \"true\"' >> $CFG; echo 'libretro_log_level = \"1\"' >> $CFG"
adb shell am start -W -n $A > /dev/null; sleep 10
game() { adb shell am force-stop $P; adb shell am start -W -n $A > /dev/null; sleep 10; }
front() { adb shell dumpsys activity activities | grep -m1 -o "topResumedActivity=.*"; }
hold() { ask FITA_GAME | cut -c1-60; }
both() { adb shell input keycombination 109 108; sleep "${1:-3}"; }
X=99; Y=100; U=19; D=20; L=21; R=22; L1=102; R1=103; L2=104; R2=105; SEL=109
many() { for n in $(seq 1 "$2"); do key "$1" 0; done; sleep 1; }
kept() { adb shell run-as $P cat shared_prefs/bars.xml shared_prefs/player.xml | grep -E "look|tune|yours|shader" | cut -c1-200; }
panel() { for t in 1 2 3 4; do case "$(front)" in *Panel*) return;; esac; both 4; done; echo "  THE PANEL DOESN'T OPEN"; }
tour() { # $1 is the first number of its pictures
panel; many $D 1; key 96 8; up "$1"0-looks 2
many $R1 2; up "$1"1-dots 2; many $R1 3; up "$1"2-crt 2; many $L1 2; many $R 5; many $D 1; many $L 8; up "$1"3-lcd-tuned 2
adb shell input tap 300 300; sleep 1; up "$1"4-touched 1; adb shell input swipe 420 360 250 360 400; up "$1"5-split 1
key $Y 1; up "$1"6-this-game 1; key 96 5; up "$1"7-used 2; kept; hold; key 97 3; up "$1"8-plays 2
adb shell run-as $P sh -c "'ls -l files/slang/tuned; cat files/slang/tuned/gba.*'"; adb logcat -d -v brief | grep -iE "shader|slang|glsl|fita-mirror" | grep -v "FM_" | cut -c1-230 | tail -25
}
for t in 1 2 3; do play; sleep 15; case "$(front)" in *Player*) break;; esac; echo "  a press was missed"; key 97 2; done; up 41-game 25; hold
both 4; front; up 42-combo 1
case "$(front)" in *Panel*) echo "BUTTONS OPEN IT";; *) echo "No buttons from here: as RetroArch hears it from the network"; ask MENU_TOGGLE; sleep 4; front; up 43-asked 1;; esac
hold; sleep 2; hold
# The page says something new each second, so nothing can be looked up: buttons, and a picture after them.
many() { for n in $(seq 1 "$2"); do key "$1" 0; done; sleep 1; }
echo "BLACK BARS"; tour 5
echo "AGAIN, AND CANCEL"; panel; many $D 1; key 96 8; up 60-again 2; many $R1 2; key 97 3; up 61-cancelled 1; kept
panel; many $D 1; key 96 8; many $R1 3; up 62-new 2; key 96 5; up 63-kept 1; kept; key 96 8; up 64-yours 2; key $SEL 0; key $SEL 2; up 66-deleted 2; kept | grep yours
echo "MORE"; many $R1 9; up 67-more 1; key 96 3; up 68-list 1; key 96 12; up 69-retroarch 8; many $L 3; up 70-its-sliders 4; key 96 6; up 71-used 2; key 97 3; up 72-plays 2; kept
echo "QUIT"; ask QUIT; ask QUIT; ask QUIT; sleep 5; adb shell am force-stop $P; adb shell am start -W -n $A > /dev/null; sleep 10
echo "FILLED"; show bars; sleep 3; key 96; sleep 12; key 97 2; key 97 2
for t in 1 2 3; do play; sleep 15; case "$(front)" in *Player*) break;; esac; echo "  a press was missed"; key 97 2; done; up 79-filled 25; hold
tour 8
panel; many $D 1; key 96 8; up 90-again 2; many $R1 9; key 96 3; key 96 12; up 91-retroarch 8; key 97 4; up 92-cancelled 2; key 97 3; up 93-plays 2; kept
adb logcat -d -v time > start/log.txt; grep -E " [WE]/FITA|look can" start/log.txt | head -20; grep -iE "shader" start/log.txt | grep -iE "fail|error" | cut -c1-220 | head -20
echo "FITA STAYS UP${slow:+, but was too slow at $slow}"
