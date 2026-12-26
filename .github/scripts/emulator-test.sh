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
exit 0
