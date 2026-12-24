#!/usr/bin/env bash
set -euo pipefail
mkdir -p qa-evidence
collect() {
  adb logcat -d -v threadtime > qa-evidence/logcat.txt || true
  adb shell dumpsys meminfo com.codephrex.chirp.next > qa-evidence/memory.txt || true
  adb exec-out screencap -p > qa-evidence/screen.png || true
  adb shell uiautomator dump /sdcard/chirp-window.xml || true
  adb pull /sdcard/chirp-window.xml qa-evidence/window.xml || true
}
trap collect EXIT
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb logcat -c
adb shell am start -W -n com.codephrex.chirp.next/com.codephrex.chirp.MainActivity | tee qa-evidence/launch.txt
grep -q 'Status: ok' qa-evidence/launch.txt
sleep 15
adb shell pidof com.codephrex.chirp.next | tee qa-evidence/pid.txt
test -s qa-evidence/pid.txt
adb shell uiautomator dump /sdcard/chirp-window.xml
adb pull /sdcard/chirp-window.xml qa-evidence/window.xml
grep -q 'SIGNATURE COLLECTION' qa-evidence/window.xml
# UI labels alone cannot establish that the GL thread rendered a frame.
adb logcat -d -s ChirpOrbRenderer:I '*:S' > qa-evidence/renderer.txt
frame="$(grep -E 'ORB_FRAME_OK (HDR RGBA16F|LDR RGBA8) [1-9][0-9]*x[1-9][0-9]*' qa-evidence/renderer.txt | tail -n 1)"
echo "$frame"
size="${frame##* }"
IFS=x read -r width height <<< "$size"
# A tiny or non-square viewport is not an acceptable signature-orb render on the QA device.
(( width >= 160 && height >= 160 && width - height <= 2 && height - width <= 2 ))
if grep -q 'Renderer error:' qa-evidence/window.xml; then exit 1; fi
adb logcat -d -b crash > qa-evidence/crash.txt
if grep -q 'com.codephrex.chirp.next' qa-evidence/crash.txt; then exit 1; fi
