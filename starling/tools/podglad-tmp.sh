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
adb logcat -c
ls -l starling/android/app/build/outputs/apk/debug/app-debug.apk | sed 's/^/CDP size /'
adb shell pm grant $P android.permission.POST_NOTIFICATIONS
prev --es screen settings; shot menu
prev --es screen settings --es page Profile; shot profil
prev --es screen settings --es page Protection; shot ochrona
adb shell input swipe 500 1900 500 500; sleep 1; shot ochrona2
prev --es screen phone --es ring sent --es lost sent; shot telefon
prev --es screen phone --es ring missed --es theme dark; shot telefon2
prev --es screen settings --es page Protection --es theme dark; shot ochronaD
prev --es screen alive; sleep 220; shot alive
adb logcat -d | grep -A25 "FATAL EXCEPTION" | head -60
adb logcat -d | grep -i "chromium.*CONSOLE\| PV " | tail -12
exit 0
