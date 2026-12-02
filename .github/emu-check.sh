#!/bin/bash
# Installs each build, opens it, and prints what is on screen (UI tree and a screenshot as base64).
set -x
show() {
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
  adb shell cat /sdcard/ui.xml | sed 's/></>\n</g' | grep -oE '(text|content-desc)="[^"]+"[^>]*bounds="[^"]+"' | head -80
}
tap_text() {
  b=$(adb shell cat /sdcard/ui.xml | sed 's/></>\n</g' | grep -E "(text|content-desc)=\"$1\"" | grep -oE 'bounds="\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]"' | head -1 | grep -oE '[0-9]+' | tr '\n' ' ')
  [ -n "$b" ] && set -- $b && adb shell input tap $(( ($1+$3)/2 )) $(( ($2+$4)/2 ))
}
for v in preview; do
  apk=$(ls app/build/outputs/apk/$v/*.apk | head -1)
  pkg=com.daveans.frequency.$v
  adb install -r -g "$apk"
  adb logcat -c
  adb shell monkey -p $pkg -c android.intent.category.LAUNCHER 1
  sleep 20
  echo "##### $v first screen"; show
  tap_text "Skip"; tap_text "Start listening"; sleep 8
  echo "##### $v after onboarding"; show
  tap_text "Search"; sleep 6
  echo "##### $v after tapping Search"; show
  tap_text "Library"; sleep 6
  echo "##### $v after tapping Library"; show
  adb exec-out screencap -p > shot-$v.png
  echo "##### $v screenshot base64 begin"; base64 -w0 shot-$v.png; echo; echo "##### end"
  echo "##### $v logcat errors"; adb logcat -d -s AndroidRuntime:E | tail -40
done
