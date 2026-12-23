# Runs on the handheld (see "Check FITA.bat"). A fixed tour of FITA Next.
P=app.mussi.fita.launcher.next
O=/data/local/tmp/fita-check/out
rm -rf $O; mkdir -p $O
# What is on the main screen, and whether FITA still answers.
front() { dumpsys activity activities | grep -E "ResumedActivity"; }
save() {
  wait
  [ -n "$(pidof $P)" ] && logcat -d -v time --pid=$(pidof $P | cut -d' ' -f1) > $O/fita-log.txt
  logcat -d -v time -b crash | grep -A40 "$P" > $O/crashes.txt
  logcat -d -v time -b system -b main | grep -E "ANR in|Reason:|not responding|focused window" | grep -v "^$" | tail -40 > $O/not-responding.txt
  dumpsys window displays | grep -E "Display: mDisplayId|mCurrentFocus|mFocusedApp" > $O/focus.txt
  dumpsys meminfo $P | head -40 > $O/memory.txt
}
# Presses a button only while FITA is in front: never in another app.
key() {
  case "$(front)" in *$P*) ;; *) echo "  FITA closed before button $1"; front >> $O/stopped.txt; shot stopped; kill -2 $R 2>/dev/null; save; echo "stopped early"; exit ;; esac
  input keyevent $1; sleep ${2:-1}
}
shot() {
  n=0
  for d in $(dumpsys SurfaceFlinger --display-id | sed -n 's/^Display \([0-9]*\).*/\1/p'); do
    n=$((n+1)); screencap -d $d -p $O/$1-screen$n.png
  done
  [ $n = 0 ] && screencap -p $O/$1-screen1.png
  echo "  $1"
}
{ getprop ro.product.model; getprop ro.build.version.release; dumpsys package $P | grep -m1 versionName; dumpsys display | grep -E "mDisplayId=|mBaseDisplayInfo=" | cut -c1-260; } > $O/device.txt
# Awake first: a sleeping screen photographs black.
input keyevent 224; sleep 1; wm dismiss-keyguard; sleep 1
logcat -c
am force-stop $P
screenrecord --time-limit 180 --bit-rate 6000000 $O/tour.mp4 >/dev/null 2>&1 &
R=$!
sleep 1
am start -W -n $P/app.mussi.fita.MainActivity > $O/start.txt 2>&1
sleep 6;  shot 01-consoles
key 22 1.5; shot 02-next-console
key 22 1.5; shot 03-another-console
key 96 3; shot 04-shelf
key 22 .4; key 22 1.5; shot 05-third-game
key 96 .6; shot 06-opening
sleep 1.5; shot 07-open
key 97 2; shot 08-put-back
# Three more systems: the shelf, and a box of each open.
for n in 1 2 3; do key 103 3; shot 1$n-system; key 96 2.4; shot 1$n-system-open; key 97 1.6; done
key 97 2.5; shot 19-back-to-consoles
# Its own screens, each by name. The menus' places change with what you use.
open() { am start -n $P/app.mussi.fita.MainActivity --es show $1 >/dev/null 2>&1; sleep ${2:-2}; }
open menu; shot 20-menu; key 97 1
open settings; shot 21-settings; key 97 1
open quick; shot 22-quick-settings; key 97 1
open apps 4; shot 23-get-apps; key 97 1
open search; key 96 .4; key 22 .4; key 96 1; shot 24-search; key 97 1
open time; shot 25-play-time; key 97 1
open romm 5; shot 26-romm
key 97 1
# The rooms: some steps on, a picture of each, as many steps back.
open looks; shot 30-look
for n in 1 2 3 4 5; do key 22 1.6; shot 31-room-$n; done
sleep 4; shot 32-room-5-later
for n in 1 2 3 4 5; do key 21 .5; done
key 97 1.5; shot 33-your-room-again
# Cappy: hello, a melon, a round of catching.
open cappy 2; shot 40-cappy
sleep 4; key 96 1; shot 41-food; key 96 2.2; shot 42-melon
sleep 5; key 97 1; key 22 .4; key 96 1; shot 43-play; key 96 5; shot 44-catching
key 22 .3; key 22 .3; key 22 3; shot 45-catching-more
key 97 2; shot 46-after-the-game; sleep 2; key 97 1; key 97 1.5
# The setup, page by page. The last press ends it.
open setup 2.5; shot 50-setup
for n in 1 2 3 4 5 6; do key 103 1.5; shot 5$n-setup; done
key 103 2; shot 57-ready
save
echo done
