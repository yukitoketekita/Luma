#!/usr/bin/env bash
# Run only in a disposable CI emulator.
set -euo pipefail
adb install -r app/build/outputs/apk/debug/*.apk
mkdir -p layouts
adb shell wm density 160
pkg=io.github.yukitoketekita.luma.stable
capture() {
  adb shell wm size "$1"
  adb shell settings put system font_scale "$2"
  adb shell cmd uimode night "$3"
  adb shell am force-stop "$pkg"
  adb shell am start -W -n "$pkg/io.github.yukitoketekita.luma.MainActivity"
  sleep 3
  adb shell dumpsys activity activities | grep 'mResumedActivity\|topResumedActivity' | grep -F "$pkg"
  adb exec-out screencap -p > "layouts/$1.png"
  adb shell uiautomator dump /sdcard/ui.xml
  adb pull /sdcard/ui.xml "layouts/$1.xml"
}
capture 390x844 1 no
capture 800x1100 1 no
capture 1280x800 1 yes
capture 320x720 1.5 no
capture 720x360 1 no
python3 - <<'PY'
import xml.etree.ElementTree as ET
nodes = ET.parse("layouts/720x360.xml").iter("node")
labels = {node.get("text") for node in nodes}
assert {"Overview","Apps","Gestures","Style"} <= labels, labels
PY
