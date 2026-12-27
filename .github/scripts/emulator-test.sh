#!/bin/bash
# Launches the debug APK in classic and glass styles, collects screenshots and logs.
set -x
PKG=ua.monosync.app.debug
ACT=$PKG/ua.monosync.ui.MainActivity
OUT=emu-out
mkdir -p $OUT
adb root || true
sleep 3
adb install -r -g app/build/outputs/apk/debug/app-debug.apk || exit 1
adb shell settings put global hidden_api_policy 1 || true

run() {
  name=$1; shift
  adb shell pm clear $PKG
  adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS || true
  adb shell 'rm -f /data/anr/*' || true
  adb logcat -c; adb logcat -b crash -c || true
  adb shell am start -W -n $ACT "$@"
  sleep 20
  adb exec-out screencap -p > $OUT/$name.png
  adb shell pidof $PKG > $OUT/$name-pid.txt || echo "NOT RUNNING" > $OUT/$name-pid.txt
  adb shell dumpsys activity activities | grep -i -E "mResumedActivity|topResumedActivity" > $OUT/$name-top.txt || true
  adb logcat -d > $OUT/$name-logcat.txt
  adb logcat -b crash -d > $OUT/$name-crash.txt || true
  echo "===== $name: pid ====="; cat $OUT/$name-pid.txt; cat $OUT/$name-top.txt
  echo "===== $name: crash buffer ====="; cat $OUT/$name-crash.txt
  echo "===== $name: ANR traces ====="
  adb shell 'ls -la /data/anr/' || true
  adb shell 'for f in /data/anr/anr_*; do [ -f "$f" ] && cat "$f"; done' > $OUT/$name-anr.txt || true
  grep -n -A80 '"main"' $OUT/$name-anr.txt | head -120
  echo "===== $name: png gzip base64 ====="
  { set +x; } 2>/dev/null
  echo "PNGB64-BEGIN $name"; gzip -c $OUT/$name.png | base64 -w0; echo; echo "PNGB64-END $name"
  set -x
  echo "===== $name: AndroidRuntime ====="
  grep -E "AndroidRuntime|FATAL|monosync" $OUT/$name-logcat.txt | grep -v -E "^\s*$" | head -300
}

run classic
run glass --es monosync.style glass
shot() {
  { set +x; } 2>/dev/null
  adb exec-out screencap -p > $OUT/$1.png
  echo "PNGB64-BEGIN $1"; gzip -c $OUT/$1.png | base64 -w0; echo; echo "PNGB64-END $1"
  set -x
}
adb logcat -b crash -c || true
adb shell cmd notification allow_listener $PKG/ua.monosync.sync.MonoListenerService || true
for look in "cash-tiles premium tiles" "cash-card premium card" "demo-classic classic tiles" "demo-bento bento tiles" "demo-glass glass tiles"; do
  set -- $look
  adb shell am force-stop $PKG
  adb shell am start -W -n $PKG/ua.monosync.DemoActivity --es style $2 --es cash $3 --ez token true
  sleep 12
  shot $1
done
# Sync button: long press opens the period menu, "own period" opens a dialog.
adb shell uiautomator dump /sdcard/ui.xml && adb pull /sdcard/ui.xml $OUT/ui.xml
XY=$(python3 -c "
import re
s=open('$OUT/ui.xml').read()
m=re.search(r'content-desc=\"(?:Sync|Синхрон)[^>]*?bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]',s)
a=list(map(int,m.groups())); print((a[0]+a[2])//2,(a[1]+a[3])//2)")
adb shell input swipe $XY $XY 900
sleep 3
shot sync-menu
adb shell uiautomator dump /sdcard/ui.xml && adb pull /sdcard/ui.xml $OUT/ui.xml
grep -q "For 6 months\|За 6 місяців" $OUT/ui.xml || { echo "SYNC MENU MISSING"; exit 1; }
adb shell pidof $PKG || { echo "DEMO CRASHED"; adb logcat -b crash -d | tail -80; exit 1; }
# Card order: long press on a card, "reorder", then drag the first row by its handle.
at() { adb shell uiautomator dump /sdcard/ui.xml >/dev/null; adb pull /sdcard/ui.xml $OUT/ui.xml >/dev/null; python3 .github/scripts/ui-at.py $OUT/ui.xml "$1"; }
adb shell am force-stop $PKG
adb shell am start -W -n $PKG/ua.monosync.DemoActivity --es style classic --ez token false
sleep 10
P=$(at "^(Чорна|Black)$"); adb shell input swipe $P $P 900; sleep 2
adb shell input tap $(at "Reorder cards|Змінити порядок"); sleep 2
A=$(at "(Drag|Перетягнути) Чорна"); B=$(at "(Drag|Перетягнути) Біла")
adb shell input swipe $A ${B% *} $((${B#* } + 20)) 1500; sleep 2
shot reorder
A=$(at "(Drag|Перетягнути) Чорна"); B=$(at "(Drag|Перетягнути) Біла")
[ ${A#* } -gt ${B#* } ] || { echo "DRAG FAILED: $A / $B"; exit 1; }
echo "DRAG OK"
# Cash card leaned by a fixed amount.
for way in "lean-left card -0.9,0.4" "lean-right card 0.6,-0.5" "lean-far card 1,1" "lean-far2 card -1,-1" "lean-tile tiles 0.9,0.3"; do
  set -- $way
  adb shell am force-stop $PKG
  adb shell am start -W -n $PKG/ua.monosync.DemoActivity --es style premium --es cash $2 --es lean "$3" --ez token true
  sleep 7
  shot $1
  timeout 20 adb shell pidof $PKG || { echo "LEAN CRASHED"; timeout 20 adb logcat -b crash -d | tail -80; exit 1; }
done
echo "LEAN OK"
# Minified build against a fake AI server: SDK reflection has to survive R8.
python3 .github/scripts/fake-ai.py > $OUT/fake-ai.txt 2>&1 &
FAKE=$!
PKG=ua.monosync.app.smoke
ACT=$PKG/ua.monosync.ui.MainActivity
adb install -r -g app/build/outputs/apk/smoke/app-smoke.apk || exit 1
adb reverse tcp:8791 tcp:8791
adb shell am force-stop ua.monosync.app.debug
run ai
# Sent to the running activity: a fresh install may recreate it and lose the first intent.
adb shell am start -W -n $ACT --es monosync.ai test
sleep 12
adb exec-out screencap -p > $OUT/ai-chat.png
{ set +x; } 2>/dev/null
echo "PNGB64-BEGIN ai-chat"; gzip -c $OUT/ai-chat.png | base64 -w0; echo; echo "PNGB64-END ai-chat"
set -x
adb logcat -b crash -d | tail -60
adb shell uiautomator dump /sdcard/ai.xml && adb pull /sdcard/ai.xml $OUT/ai.xml
adb shell am start -W -n $ACT --es monosync.ai receipt
sleep 12
adb exec-out screencap -p > $OUT/receipt.png
{ set +x; } 2>/dev/null
echo "PNGB64-BEGIN receipt"; gzip -c $OUT/receipt.png | base64 -w0; echo; echo "PNGB64-END receipt"
set -x
adb logcat -b crash -d | tail -60
adb shell uiautomator dump /sdcard/receipt.xml && adb pull /sdcard/receipt.xml $OUT/receipt.xml
kill $FAKE
cat $OUT/fake-ai.txt
grep -q SMOKE-OK $OUT/ai.xml || { echo "AI SMOKE FAILED"; exit 1; }
grep -q SMOKE-SHOP $OUT/receipt.xml || { echo "RECEIPT SMOKE FAILED"; exit 1; }
echo "AI SMOKE PASSED"
# The same through the sensor, swinging both ways.
adb shell settings put global animator_duration_scale 1
adb shell am force-stop ua.monosync.app.debug
timeout 90 adb shell am start -W -n ua.monosync.app.debug/ua.monosync.DemoActivity --es style premium --es cash card --ez token true
sleep 8
for n in 1 2 3; do for g in 1:7:7 3:7:6 4:8:4 2:9:3 0:7:7 -2:6:8 -4:5:8 -3:7:6 0:7:7 4:7:6; do timeout 20 adb emu sensor set acceleration $g; sleep 0.7; done; done; sleep 1
timeout 20 adb shell pidof ua.monosync.app.debug || { echo "SENSOR LEAN FAILED"; timeout 20 adb logcat -b crash -d | tail -80; exit 1; }
shot lean-sensor
echo "SENSOR OK"
exit 0
