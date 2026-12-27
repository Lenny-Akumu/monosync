#!/bin/bash
# Leaned card through many angles, then a plain system view in the same perspective.
PKG=ua.monosync.app.debug
DEMO=$PKG/ua.monosync.DemoActivity
mkdir -p emu-out
adb install -r -g app/build/outputs/apk/debug/app-debug.apk || exit 1
adb logcat -b crash -c
alive() { timeout 20 adb shell pidof $PKG >/dev/null; }
shot() { timeout 30 adb exec-out screencap -p > emu-out/$1.png; echo "PNGB64-BEGIN $1"; gzip -c emu-out/$1.png | base64 -w0; echo; echo "PNGB64-END $1"; }
report() { if alive; then echo "RESULT $1 OK"; else echo "RESULT $1 DEAD"; timeout 20 adb shell true || { echo "RESULT emulator gone"; exit 1; }; adb logcat -b crash -d | tail -60; fi; }
card() {
  adb shell am force-stop $PKG
  timeout 60 adb shell am start -W -n $DEMO --es style premium --es cash $2 --es lean "$3" --ez token true >/dev/null
  sleep 8; shot $1; report $1
}
plain() {
  adb shell settings put global animator_duration_scale 1
  adb shell am force-stop $PKG
  timeout 60 adb shell am start -W -n $DEMO --ez plain true >/dev/null
  sleep 25; shot plain; report plain
}
[ "$1" = plain ] && { plain; adb shell settings put global animator_duration_scale 0; }
card left card -0.9,0.4
card right card 0.6,-0.5
card tile tiles 0.9,0.3
card far card 1,1
card far2 card -1,-1
adb shell settings put global animator_duration_scale 1
adb shell am force-stop $PKG
timeout 60 adb shell am start -W -n $DEMO --es style premium --es cash card --ez token true >/dev/null
sleep 6
for i in 1 2 3; do for g in 1:7:7 3:7:6 4:8:4 2:9:3 0:7:7 -2:6:8 -4:5:8 -3:7:6; do timeout 20 adb emu sensor set acceleration $g >/dev/null; sleep 0.7; done; done
timeout 20 adb emu sensor set acceleration 3:7:6; sleep 1
shot sensor; report sensor
exit 0
