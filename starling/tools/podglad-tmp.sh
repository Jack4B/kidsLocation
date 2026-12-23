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
prev --es focus c; shot panel-powod
prev --es focus a --es wide 1; shot panel-osoba
prev --es wide 1; shot panel-lista
prev --es screen phone; shot telefon
prev --es screen phone --es focus c --es theme dark; shot telefon-powod
prev --es screen phone --es lost on --es ring on; shot telefon-zgubiony
prev --es screen settings --es page Family; shot rodzina
prev --es screen history; sleep 8; tap "7 dni"; sleep 3; shot tydzien
prev --es screen chat; adb shell input keyevent 3; sleep 1; adb shell cmd statusbar expand-notifications; shot odpowiedzi; adb shell cmd statusbar collapse
adb shell locksettings set-pin 1234
prev --es screen ring; adb shell input keyevent 26; sleep 7; shot dzwoni
echo "CDP ring $(adb shell dumpsys audio | grep -A12 'STREAM_ALARM:' | grep -i 'streamVolume\|Current' | tr '\n' ' ')"
echo "CDP players $(adb shell dumpsys audio | grep -c 'state:started.*USAGE_ALARM')"
tap "Mam go, wycisz"; sleep 2; shot po-wyciszeniu
echo "CDP after $(adb shell dumpsys audio | grep -A12 'STREAM_ALARM:' | grep -i 'streamVolume' | tr '\n' ' ')"
adb shell input keyevent 224; sleep 1; adb shell am force-stop $P
adb shell am start -W -n $P/app.starlingmap.PreviewActivity --es screen lost >/dev/null; sleep 1; adb shell input keyevent 26; sleep 9; shot zgubiony
adb shell input keyevent 3; sleep 2; shot zgubiony-powiadomienie
adb logcat -d | grep -A25 "FATAL EXCEPTION" | head -60
adb logcat -d | grep -i "chromium.*CONSOLE\| PV " | tail -12
exit 0
