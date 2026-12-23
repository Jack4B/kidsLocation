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
prev; shot dom
prev --es theme dark --es note "Lokalizacja jest wyłączona"; shot dom-ciemny
prev --es focus 1; shot osoba
prev --es screen settings; shot menu
for c in Udostępnianie Powiadomienia Bezpieczeństwo Rodzina "Historia podróży" Wygląd Aplikacja; do tap "$c"; shot "$(echo $c | tr ' ' _)"; adb shell input keyevent BACK; sleep 1; done
prev --es screen settings --es theme dark; shot menu-ciemne
adb shell settings put system font_scale 1.3
prev; shot dom-duza-czcionka
prev --es focus 1; shot osoba-duza
adb shell settings put system font_scale 1.0
prev --es screen history; shot historia
adb shell am force-stop $P; adb shell am start -W -n $P/app.starlingmap.MainActivity; sleep 12; shot aplikacja-start
adb logcat -d | grep -A25 "FATAL EXCEPTION" | head -80
exit 0
