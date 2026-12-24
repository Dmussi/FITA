# Runs in CI against an emulator: installs the preview, gives it a made-up
# library, opens every screen, and fails when FITA closes on the way.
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
# As a new player sees it.
adb shell am start -W -n $A; up 01-first-start 12
for n in 1 2 3 4 5 6; do key 103; up "02-setup-$n" 1; done
key 103; up 03-no-games 2
# Then with games: made up, so nothing here belongs to anyone.
adb shell am force-stop $P
python3 tools/device/library.py start/library || exit 1
adb push start/library /data/local/tmp/ > /dev/null; adb shell chmod -R a+rX /data/local/tmp/library
adb shell run-as $P sh -c "'mkdir -p files/made && cp /data/local/tmp/library/*.jpg files/made/ && cp /data/local/tmp/library/library.json files/library.json && cp /data/local/tmp/library/plays.json files/plays.json && cp /data/local/tmp/library/collections.json files/collections.json'"
adb shell am start -W -n $A; up 10-consoles 9
key 22; up 11-next-console; key 96; up 12-shelf 5; key 22; key 22; up 13-game
key 96; up 14-open 5; key 97; up 15-back 4; key 103; up 16-next-system 4; key 96; up 17-open 5
# In it goes. No emulator is here, so FITA says so.
key 96 0; up 17-going-in 1; up 17-no-emulator 7; key 97 2; key 97 4; key 97; up 18-consoles 4
for s in menu settings quick apps search time; do show $s; up "20-$s" 4; key 97 2; done
# Into a console there is a model of, and the television comes on.
show in:nes; up 25-nes 5; key 96; up 26-nes-open 5; key 96 0; for n in 1 2 3 4 5 6 7; do up "27-nes-in-$n" .4; done; up 28-nes-after 6; key 97 2; key 97 4; key 97 2; key 97 2
for s in snes psx gba; do show in:$s; sleep 5; key 96; sleep 4; key 96 0; for n in 1 2 3 4 5; do up "29-$s-in-$n" .3; done; up 29-$s-after 6; key 97 2; key 97 4; key 97 2; key 97 2; done
show looks; up 30-look; for n in 1 2 3 4 5; do key 22; up "31-room-$n" 1; done; key 22; key 97; up 32-after
show cappy; up 40-cappy 3; sleep 3; key 96; up 41-food 1; key 96; up 42-melon 1; sleep 5; key 97; key 22; key 96; key 96; up 43-catching 5; key 97; up 44-caught; key 97; key 97; up 45-shelf
show setup; up 50-setup 3; key 97; key 20; key 96; up 51-skipped
# Away and back, and turned off and on: the screen's surface is made anew.
key 3 3; adb shell am start -W -n $A > /dev/null; up 60-back-again 5
key 26 2; key 26 2; adb shell wm dismiss-keyguard; adb shell am start -n $A > /dev/null; up 61-awake 5
adb logcat -d -v time > start/log.txt
echo "FITA STAYS UP${slow:+, but was too slow at $slow}"
