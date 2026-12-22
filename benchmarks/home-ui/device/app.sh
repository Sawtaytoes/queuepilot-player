#!/system/bin/sh
# Measures the installed QueuePilot app, read-only: Home, then one library grid. It opens a page
# only when the focused item's name is the expected one, so it can never start a title.
#   sh app.sh <tag> | hid -
D=/data/local/tmp/bench
O=$D/out
P=dev.queuepilot.player.prototype
run=$1-app
mkdir -p $O
mkdir $D/lock || exit 1
trap 'rmdir $D/lock' EXIT
send() { cat $D/keys/$1.json; sleep $(cat $D/keys/$1.seconds); }
press() { for key in "$@"; do input keyevent $key; sleep 0.6; done; }
memory() { dumpsys meminfo $P | grep -E 'TOTAL PSS|Native Heap:|Java Heap:|Graphics:'; }

open() { # the name that the focused item must have
  uiautomator dump $D/window.xml > /dev/null 2>&1
  name=$(sed 's/<node/\n<node/g' $D/window.xml | grep 'focused="true"' | sed 's/.*content-desc="\([^"]*\)".*/\1/')
  rm $D/window.xml
  case "$name" in
    $1*) input keyevent 23 ;;
    *) echo "stopped: the focused item is not $1" >> $O/$run.start; am force-stop $P; exit 1 ;;
  esac
}

measure() {
  dumpsys gfxinfo $P reset > /dev/null
  ( while [ ! -e $D/scene-done ]; do sleep 0.9; dumpsys gfxinfo $P framestats; done | grep -E '^[0-9]+,' > $O/$run.$1.framestats ) &
  send $1
  touch $D/scene-done
  wait
  rm $D/scene-done
}

send register
sleep 1.5
am force-stop $P
sleep 1
timeout 20 am start -W -n $P/dev.queuepilot.player.MainActivity | grep -E 'TotalTime|LaunchState' > $O/$run.start
sleep 5
# Back leaves "Who's watching" and keeps the saved choice.
press 4
sleep 4
memory > $O/$run.open
measure app-home
press 21 21 21 21 20 20 20 20
open Movies
sleep 2
press 22 22
open Movies
sleep 4
measure app-grid
memory > $O/$run.after
am force-stop $P
