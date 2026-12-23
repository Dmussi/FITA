# Runs on the handheld (see "Check FITA.bat"). A fixed tour of FITA Next.
P=app.mussi.fita.launcher.next
O=/data/local/tmp/fita-check/out
rm -rf $O; mkdir -p $O
key() { input keyevent $1; sleep ${2:-1}; }
shot() {
  n=0
  for d in $(dumpsys SurfaceFlinger --display-id | sed -n 's/^Display \([0-9]*\).*/\1/p'); do
    n=$((n+1)); screencap -d $d -p $O/$1-screen$n.png
  done
  [ $n = 0 ] && screencap -p $O/$1-screen1.png
  echo "  $1"
}
{ getprop ro.product.model; getprop ro.build.version.release; dumpsys package $P | grep -m1 versionName; dumpsys display | grep -E "mDisplayId=|mBaseDisplayInfo=" | cut -c1-260; } > $O/device.txt
logcat -c
am force-stop $P
screenrecord --time-limit 55 --bit-rate 6000000 $O/tour.mp4 >/dev/null 2>&1 &
sleep 1
am start -W -n $P/app.mussi.fita.MainActivity > $O/start.txt 2>&1
sleep 4;  shot 01-consoles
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
wait
[ -n "$(pidof $P)" ] && logcat -d -v time --pid=$(pidof $P | cut -d' ' -f1) > $O/fita-log.txt
logcat -d -v time -b crash | grep -A40 "$P" > $O/crashes.txt
dumpsys meminfo $P | head -40 > $O/memory.txt
echo done
