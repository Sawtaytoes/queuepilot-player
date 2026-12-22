#!/system/bin/sh
# One measured run of each named app, on the TV. Its output is the keyboard's input, so every
# message goes to a file:  sh run.sh <tag> <stalls: true|false> <app>... | hid -
D=/data/local/tmp/bench
O=$D/out
tag=$1; stalls=$2; shift 2
mkdir -p $O
# Two runs at once would send keys to each other's app.
mkdir $D/lock || exit 1
trap 'rmdir $D/lock' EXIT
send() { cat $D/keys/$1.json; sleep $(cat $D/keys/$1.seconds); }
memory() { dumpsys meminfo $1 | grep -E 'TOTAL PSS|Native Heap  |Dalvik Heap  |Graphics:|Java Heap:|Native Heap:|Code:' ; }

send register
sleep 1.5
for app in "$@"; do
  package=dev.queuepilot.bench.$app; run=$tag-$app
  am force-stop $package
  sleep 1
  logcat -c
  timeout 20 am start -W -n $package/.MainActivity --el t0 $(date +%s%3N) | grep -E 'TotalTime|LaunchState' > $O/$run.start
  sleep 4
  logcat -d -s BENCH:I | grep posters >> $O/$run.start
  memory $package > $O/$run.open
  layer=$(dumpsys SurfaceFlinger --list | grep "$package/" | grep '#' | tail -1)
  echo "layer $layer" >> $O/$run.start
  for scene in vertical singles held mixed; do
    [ $scene = held -o $scene = mixed ] && send next
    am broadcast -a dev.queuepilot.bench.START --ez stalls $stalls -p $package > /dev/null
    dumpsys SurfaceFlinger --latency-clear "$layer"
    # SurfaceFlinger keeps 128 frames, about 2.1 seconds, so read it often enough to lose none.
    ( while [ ! -e $D/scene-done ]; do sleep 0.9; dumpsys SurfaceFlinger --latency "$layer"; done > $O/$run.$scene.latency ) &
    send $scene
    touch $D/scene-done
    am broadcast -a dev.queuepilot.bench.STOP --es file $scene.json -p $package > /dev/null
    wait
    rm $D/scene-done
    cp /sdcard/Android/data/$package/files/$scene.json $O/$run.$scene.json
  done
  memory $package > $O/$run.after
  logcat -d -s BENCH:E AndroidRuntime:E ReactNativeJS:W >> $O/$run.start
  am force-stop $package
done
