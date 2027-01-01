# Runs in CI against an emulator: a game in FITA's own player, from the shelf. The game is made here: a red screen.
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
focus() { echo "FOCUS $1:"; adb shell dumpsys window displays | grep -i "mCurrentFocus\|mFocusedApp\|TopFocusedDisplay" ; adb shell dumpsys window | grep -i "mTopFocusedDisplayId\|topFocusedDisplay"; }
adb shell su 0 setprop persist.gammaos.performance_mode max; adb shell su 0 setprop persist.gammaos.fan_mode auto; adb shell su 0 setprop persist.gammaos.multidisplay.split_brightness 1; adb shell su 0 setprop persist.sys.gammaeq.enable 1
adb shell settings put global overlay_display_devices 720x540/160; sleep 4
D=$(adb shell dumpsys display | grep -o "displayId [0-9]*" | sort -u | grep -v " 0$" | head -1 | cut -d" " -f2); D=${D:-2}; echo "SECOND SCREEN $D"
adb shell am force-stop $P; adb shell am start -W -n $A; sleep 10; up 40-two-screens
play; up 41-game 40; ask MENU_TOGGLE; up 41-menu 5; ask MENU_TOGGLE; sleep 2; focus before
echo "STATUS untouched: $(ask GET_STATUS)"
adb shell input -d $D swipe 600 480 100 480 200; up 42-touched 4; focus after
echo "STATUS touched: $(ask GET_STATUS)"
up 43-controls 8
echo "GAME: $(ask FITA_GAME)"; for n in 0 1 2 3 4 5 6 7 8 9; do ask "FITA_SLOT $n\\nSAVE_STATE"; done; up 44-saved 5; ask FAST_FORWARD; up 44-fast 4; ask FAST_FORWARD; ask FPS_TOGGLE; up 44-fps 4; ask FPS_TOGGLE; echo "GAME: $(ask FITA_GAME)"
# Two discs that do nothing but start: enough to see that the emulator has both, and changes them.
pip install -q pycdlib 2> /dev/null || pip install -q --break-system-packages pycdlib
python3 - <<'PY'
import io, struct, pycdlib
from pathlib import Path
exe = bytearray(4096); exe[:8] = b"PS-X EXE"
for at, x in ((0x10, 0x80010000), (0x18, 0x80010000), (0x1C, 2048), (0x30, 0x801FFFF0), (2048, 0x08004000)): exe[at:at + 4] = struct.pack("<I", x)
cnf = b"BOOT = cdrom:\\MAIN.EXE;1\r\nTCB = 4\r\nEVENT = 10\r\nSTACK = 801FFFF0\r\n"
bcd = lambda x: x // 10 * 16 + x % 10
for n in (1, 2):
    iso = pycdlib.PyCdlib(); iso.new(sys_ident="PLAYSTATION", vol_ident=f"DISC{n}")
    iso.add_fp(io.BytesIO(cnf), len(cnf), "/SYSTEM.CNF;1"); iso.add_fp(io.BytesIO(bytes(exe)), len(exe), "/MAIN.EXE;1")
    out = io.BytesIO(); iso.write_fp(out); d = out.getvalue() + bytes(2048 * 150 * n); raw = bytearray()
    for at in range(len(d) // 2048):
        t = at + 150; raw += b"\0" + b"\xff" * 10 + b"\0" + bytes((bcd(t // 4500), bcd(t // 75 % 60), bcd(t % 75), 2)) + b"\0\0\x08\0" * 2 + d[at * 2048:at * 2048 + 2048] + bytes(280)
    b = Path(f"start/Two Discs (World) (Disc {n})"); b.with_name(b.name + ".bin").write_bytes(raw)
    b.with_name(b.name + ".cue").write_text(f'FILE "{b.name}.bin" BINARY\n  TRACK 01 MODE2/2352\n    INDEX 01 00:00:00\n')
PY
adb shell mkdir -p /sdcard/ROMs/psx; for n in 1 2; do for x in bin cue; do adb push "start/Two Discs (World) (Disc $n).$x" /sdcard/ROMs/psx/ > /dev/null; done; done; rm -f start/*.bin
adb shell am force-stop $P; adb shell am start -W -n $A; sleep 10; show in:psx; up 60-one-box 6; key 96; sleep 5; key 96; up 61-two-discs 40
echo "DISCS: $(ask FITA_GAME)"; adb shell run-as $P sh -c "'cat files/player/discs/*/*.m3u'"
ask DISK_EJECT_TOGGLE; ask DISK_NEXT; ask DISK_EJECT_TOGGLE; up 62-second 3; echo "DISCS: $(ask FITA_GAME)"
# The artwork goes to a folder of its own, with what is there already left as it is.
adb shell run-as $P sh -c "'mkdir -p files/art/gba/covers files/art/gba/picked/covers && echo new > files/art/gba/covers/a.png && echo mine > files/art/gba/covers/b.png && echo p > files/art/gba/picked/covers/a.png && echo \"{\\\"a\\\":{\\\"d\\\":\\\"new\\\"},\\\"b\\\":{\\\"d\\\":\\\"b\\\"}}\" > files/art/gba/about.json'"
adb shell "mkdir -p /sdcard/FITA/artwork/gba/covers; echo old > /sdcard/FITA/artwork/gba/covers/a.png"
printf '%s' '{"a":{"d":"old"}}' > about.json; adb push about.json /sdcard/FITA/artwork/gba/about.json > /dev/null
adb shell am force-stop $P; adb shell am start -W -n $A; sleep 10; show art; up 70-art 3; key 20; key 96; up 71-moved 4
echo "LIGHT:"; adb shell su 0 sh -c "'CLASSPATH=$(adb shell pm path $P | head -1 | cut -d: -f2 | tr -d "\r") app_process / app.mussi.fita.Light 0 250'" 2>&1 | head -8; sleep 1; adb shell settings get system screen_brightness; adb shell dumpsys display | grep -i "mScreenBrightness=\|mCurrentScreenBrightnessSetting" | head -4
echo "MOVED:"; adb shell "cd /sdcard/FITA/artwork; for f in .nomedia gba/covers/a.png gba/covers/b.png gba/picked/covers/a.png gba/about.json; do echo \$f: \$(cat \$f); done"; echo "LEFT:"; adb shell run-as $P ls files/art
adb shell "ls -lR /sdcard/RetroArch/states"
adb shell input -d $D tap 110 379; up 45-shaders 5; adb shell input -d $D tap 200 200; up 45-shader-on 25; adb shell input -d $D tap 70 90; up 45-shader-back 4
adb shell appops set $P WRITE_SETTINGS allow
adb shell input -d $D swipe 600 480 100 480 200; up 46-device 6; adb shell input -d $D swipe 180 393 500 393 400; up 47-slid 4; adb shell input -d $D tap 280 159; up 48-performance 4; adb shell input -d $D tap 110 159; up 49-dark 3; adb shell input -d $D tap 110 159; up 50-awake 2; adb shell settings get system screen_brightness
adb shell input keyevent 96; focus keys
adb shell input keyevent 3; up 45-home 5; echo "STATUS behind: $(ask GET_STATUS)"
adb shell run-as $P cat files/last-game.txt
# The black bars, with no RetroArch beside: FITA goes to the folder itself.
adb shell am force-stop $P; adb shell am start -W -n $A; sleep 10; show bars; up 80-bars 3; key 96; up 81-bars-on 12
adb shell "ls /sdcard/RetroArch/config /sdcard/RetroArch/config/fita; cat /sdcard/RetroArch/config/mGBA/mGBA.*"
key 97 2; key 97 2; play; up 82-filled 40; echo "FILLED: $(ask GET_STATUS)"
there() { adb shell uiautomator dump --display $D /sdcard/u2.xml > /dev/null 2>&1; adb pull /sdcard/u2.xml start/u2.xml > /dev/null 2>&1; python3 tools/device/find.py start/u2.xml "$1"; }
tap2() { for t in 1 2 3 4; do xy=$(there "$1"); [ -n "$xy" ] && { echo "  touched $1 on the second screen"; adb shell input -d $D tap $xy; sleep 3; return; }; sleep 2; done; echo "  NOT THERE on the second screen: $1"; }
for t in 1 2 3; do [ -n "$(there Shader)" ] && break; adb shell input -d $D swipe 600 480 100 480 200; sleep 4; done
tap2 Shader; up 83-list 3; tap2 "FITA's Looks"; tap2 LCD; up 84-looks 5; tap2 "Fine-Tune"; up 85-tune 3
ask "FITA_TUNE FM_COLOR 0"; up 86-grey 3; ask "FITA_TUNE FM_COLOR 1\\nFITA_TUNE FM_WARM -1"; up 87-cold 3; ask "FITA_TUNE FM_WARM 0"
xy=$(there Color); y=$(echo $xy | cut -d" " -f2); adb shell input -d $D swipe 360 $((y + 28)) 60 $((y + 28)) 600; up 88-slid 3
adb shell "cat /sdcard/RetroArch/config/mGBA/mGBA.slangp; grep video_driver /sdcard/Android/data/$P/files/player.cfg"; adb shell run-as $P grep tune shared_prefs/bars.xml
# It's there again when the game starts again.
adb shell am force-stop $P; adb shell am start -W -n $A; sleep 10; play; up 89-kept 40; adb shell "cat /sdcard/RetroArch/config/mGBA/mGBA.slangp"
adb shell am force-stop $P; adb shell am start -W -n $A; sleep 10; show bars; sleep 3; key 96; up 90-bars-off 12; adb shell "ls -R /sdcard/RetroArch/config | head -20"
adb shell "ls -lR /sdcard/RetroArch | head -40; head -c 600 /sdcard/Android/data/$P/files/player.cfg; grep -c = /sdcard/Android/data/$P/files/player.cfg; grep network_cmd /sdcard/Android/data/$P/files/player.cfg"
adb logcat -d -v time | grep -i "RetroArch\|libretro\|linker\|dlopen" | tail -80
adb logcat -d -v time > start/log.txt
echo "FITA STAYS UP${slow:+, but was too slow at $slow}"
