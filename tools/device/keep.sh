# Runs in CI against an emulator with one screen: what is changed in the player's menu is kept, with the black bars filled as well.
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
front() { adb shell dumpsys activity activities | grep -m1 -o "topResumedActivity=.*"; }
start() { adb shell am force-stop $P; adb shell am start -W -n $A > /dev/null; sleep 10; for t in 1 2 3; do play; sleep 15; case "$(front)" in *Player*) break;; esac; echo "  a press was missed"; key 97 2; done; sleep 15; }
cfg() { adb shell "grep -E '^(video_fps_show|savefile_directory|savestate_directory|aspect_ratio_index|video_shader_enable|auto_shaders_enable|video_scale_integer|video_driver|audio_mute_enable) ' $CFG" | tr '\n' ';'; echo; }
end() { ask QUIT; ask QUIT; ask QUIT; sleep 6; front; }
adb shell "mkdir -p /sdcard/MySaves /sdcard/MyStates"
echo "PLAIN"; cfg; start; ask FPS_TOGGLE; end; cfg
adb shell am force-stop $P; adb shell am start -W -n $A > /dev/null; sleep 10; show bars; sleep 3; key 96; sleep 12; key 97 2; key 97 2
echo "FILLED, QUIT: off again, with other folders"; adb shell "sed -i 's#^savefile_directory .*#savefile_directory = \"/storage/emulated/0/MySaves\"#;s#^savestate_directory .*#savestate_directory = \"/storage/emulated/0/MyStates\"#' $CFG"; cfg; adb shell cat /sdcard/RetroArch/config/mGBA/mGBA.cfg
start; up 40-filled 1; ask FPS_TOGGLE; ask SAVE_STATE; sleep 3; end; cfg; adb shell "ls -R /sdcard/MySaves /sdcard/MyStates"
echo "FILLED, MENU AND KILLED: on"; start; ask FPS_TOGGLE; ask FITA_MENU; up 41-menu 3; ask FITA_MENU; up 42-closed 3; adb shell am force-stop $P; cfg
echo "BY HAND, IN THE MENU"; start; ask FITA_MENU; sleep 3; key 97 2; up 43-main 1; for n in 1 2 3 4 5 6; do key 20 1; done; up 44-down 1
start; up 45-again 1; end; cfg; adb shell "grep -c = $CFG"
adb logcat -d -v time > start/log.txt; grep -iE "RetroArch.*(Overrid|Config)" start/log.txt | cut -c1-200 | tail -30
echo "FITA STAYS UP${slow:+, but was too slow at $slow}"
