#!/bin/bash
# Temporary: removed before the merge.
P=app.kidslocation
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
texts() { adb shell uiautomator dump /sdcard/u.xml >/dev/null; adb pull /sdcard/u.xml /tmp/u.xml >/dev/null; echo "PVX $1: $(grep -o 'text="[^"]*"' /tmp/u.xml | sed 's/text=//' | grep -v '""' | tr '\n' ' ')"; }
curl -sSL -o /tmp/r.apk https://github.com/Jack4B/kidsLocation/releases/download/apk-2.7.2-142/kidslocation-2.7.2-142.apk
adb uninstall $P >/dev/null 2>&1; adb install /tmp/r.apk; adb root; sleep 4
adb shell am start -W -n $P/app.starlingmap.ui.SettingsActivity | sed 's/^/PVX /'; sleep 6; texts start
tap Aplikacja; sleep 3; texts app
tap "Sprawdź aktualizację"; sleep 8; texts checked
tap "Pobierz i zainstaluj"; sleep 4; texts install
adb shell appops set $P REQUEST_INSTALL_PACKAGES allow
adb shell am force-stop $P; adb shell am start -W -n $P/app.starlingmap.ui.SettingsActivity >/dev/null; sleep 5; tap Aplikacja; sleep 2; tap "Sprawdź aktualizację"; sleep 8; tap "Pobierz i zainstaluj"; sleep 15; texts confirm
tap Update; tap UPDATE; sleep 15; adb shell dumpsys package $P | grep versionName | sed 's/^/PVX /'
adb logcat -d | grep -A25 "FATAL EXCEPTION" | head -40
exit 0
