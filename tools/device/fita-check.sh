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
screenrecord --time-limit 100 --bit-rate 6000000 $O/tour.mp4 >/dev/null 2>&1 &
R=$!
sleep 1
am start -W -n $P/app.mussi.fita.MainActivity > $O/start.txt 2>&1
sleep 5;  shot 01-consoles
key 22;   shot 02-next-console
key 96 3; shot 03-shelf
key 22; key 22; shot 04-third-game
key 96 .7; shot 05-opening
sleep 1.5; shot 06-open
key 97 2; shot 07-put-back
key 103 3; shot 08-next-system
key 96 3; shot 09-its-box-open
key 97 2
key 108 2; shot 10-menu-after-letting-go
key 97 1; shot 11-menu-closed
key 97 2; shot 12-back-to-consoles
key 106 2; shot 13-quick-settings
key 97 1
key 100 1; key 96 .5; key 22 .5; key 96 1; shot 16-search
key 97 1
key 108 1; key 20 .5; key 96 2; shot 17-play-time
key 97 1
# Get Apps is the third row of the menu here. It is only looked at: nothing is installed.
key 108 1; key 20 .5; key 20 .5; key 96 4; shot 14-get-apps
key 103 2; key 103 2; shot 15-another-kind
key 97 1
save
echo done
