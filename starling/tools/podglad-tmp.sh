#!/bin/bash
# Temporary: removed before the merge.
P=app.kidslocation
adb install -r starling/android/app/build/outputs/apk/debug/app-debug.apk
adb shell settings put global window_animation_scale 0
adb shell settings put global hide_error_dialogs 1
shot() { sleep 2; adb exec-out screencap -p > /tmp/s.png; convert /tmp/s.png -resize 432x -quality 72 /tmp/s.jpg; echo "SHOT $1 $(base64 -w0 /tmp/s.jpg)"; }
prev() { adb shell am force-stop $P; adb shell am start -W -n $P/app.starlingmap.PreviewActivity "$@" >/dev/null; sleep 4; }
tap() {
  adb shell uiautomator dump /sdcard/u.xml >/dev/null; adb pull /sdcard/u.xml /tmp/u.xml >/dev/null
  xy=$(python3 -c "
import re,sys
s=open('/tmp/u.xml').read()
m=re.search(r'text=\"'+re.escape(sys.argv[1])+r'\"[^>]*bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]',s)
a=list(map(int,m.groups())); print((a[0]+a[2])//2,(a[1]+a[3])//2)" "$1") && adb shell input tap $xy
}
try() { echo "PVX == $1"; adb logcat -c; adb shell am force-stop $P; adb shell am start -W -n $P/app.starlingmap.ProbeActivity >/dev/null; sleep 6
 adb shell dumpsys audio | grep -a "usage=USAGE_ALARM" | tail -3 | sed 's/^/PVX /'; adb shell dumpsys vibrator_manager | grep -ai "mCurrentVibration\|kidslocation" | head -4 | sed 's/^/PVX /'
 sleep 8; adb logcat -d | grep PVX; adb logcat -d | grep -A25 "FATAL EXCEPTION" | head -40; }
adb shell cmd audio set-volume 4 1 || true
adb shell settings get system alarm_alert | sed 's/^/PVX alarm /'
try normal
adb shell settings put system alarm_alert content://media/external/audio/media/99999
try broken-alarm
adb shell settings put system ringtone content://media/external/audio/media/99998
try broken-both
exit 0
