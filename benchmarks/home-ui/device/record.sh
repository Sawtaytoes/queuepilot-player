#!/system/bin/sh
# Records held scrolling of one app, to look for cards that are missing or have no picture.
#   sh record.sh <tag> <app> | hid -
D=/data/local/tmp/bench
tag=$1; package=dev.queuepilot.bench.$2
mkdir -p $D/out
send() { cat $D/keys/$1.json; sleep $(cat $D/keys/$1.seconds); }
send register
am force-stop $package
sleep 1.5
am start -W -n $package/.MainActivity > /dev/null
sleep 4
screenrecord --size 1280x720 --bit-rate 12000000 --time-limit 9 $D/out/$tag-$2.mp4 > /dev/null &
sleep 1
send record
wait
am force-stop $package
