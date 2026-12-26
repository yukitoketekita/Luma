#!/usr/bin/env bash
# Run only in a disposable CI emulator.
set -euo pipefail
adb install -r app/build/outputs/apk/debug/*.apk
mkdir -p layouts
adb shell wm density 160
pkg=io.github.yukitoketekita.luma.stable.actions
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
assert {"Overview","Menu","Gestures","Style"} <= labels, labels
PY

# Exercise a clean install in the disposable emulator only.
[[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]] || exit 1
capture 390x844 1 no
adb shell input tap 146 773
sleep 1
adb exec-out screencap -p > layouts/menu.png
adb shell uiautomator dump /sdcard/menu.xml
adb pull /sdcard/menu.xml layouts/menu.xml
grep -q 'Radial menu' layouts/menu.xml
adb shell settings put secure enabled_accessibility_services "$pkg/io.github.yukitoketekita.luma.Light"
adb shell settings put secure accessibility_enabled 1
sleep 3
adb shell input tap 366 481
sleep 1
adb exec-out screencap -p > layouts/actions.png
adb shell input tap 366 481
sleep 1
# Verify shade dispatch and resident notification on a disposable emulator.
adb logcat -c
adb shell input swipe 366 481 264 620 300
sleep 1
adb exec-out screencap -p > layouts/shade.png
adb shell cmd statusbar collapse
sleep 1
adb shell pidof "$pkg"
adb shell settings delete secure enabled_accessibility_services
adb shell am force-stop "$pkg"
adb shell run-as "$pkg" mkdir -p shared_prefs
adb shell "run-as $pkg sh -c 'cat > shared_prefs/luma.xml'" <<'XML'
<map><boolean name="keep.resident" value="true"/></map>
XML
adb shell pm grant "$pkg" android.permission.POST_NOTIFICATIONS
adb shell am start -W -n "$pkg/io.github.yukitoketekita.luma.MainActivity"
adb shell settings put secure enabled_accessibility_services "$pkg/io.github.yukitoketekita.luma.Light"
adb shell settings put secure accessibility_enabled 1
sleep 4
adb logcat -d -s Luma:W AndroidRuntime:E > layouts/notification-log.txt
adb shell dumpsys notification | grep -F "$pkg" > layouts/notification.txt || true
grep -E 'NotificationRecord.*id=801 ' layouts/notification.txt
if grep -E 'FATAL EXCEPTION|Cannot start foreground controls|Resources\$NotFoundException' layouts/notification-log.txt; then exit 1; fi
adb shell input swipe 366 481 264 620 300
sleep 2
adb exec-out screencap -p > layouts/resident.png
adb shell cmd statusbar collapse
sleep 1
adb shell pidof "$pkg"
# Topmost icon is Screenshot. Use only a blank emulator with the app in front.
adb shell input swipe 366 481 350 305 300
sleep 3
adb shell ls /sdcard/Pictures/Screenshots/ | grep -i screenshot
adb shell input keyevent KEYCODE_BACK
adb shell am start -W -n "$pkg/io.github.yukitoketekita.luma.MainActivity"
sleep 2
# Swipe toward the fourth of six targets (Home), then verify the foreground changed.
adb shell input swipe 366 481 205 530 300
sleep 2
adb shell dumpsys activity activities > layouts/after-home.txt
grep -E 'mResumedActivity|topResumedActivity' layouts/after-home.txt | grep -i launcher
adb shell settings delete secure enabled_accessibility_services

# Seed a single app shortcut in this disposable debug install for the mixed ring.
adb shell am force-stop "$pkg"
adb shell run-as "$pkg" mkdir -p shared_prefs
adb shell "run-as $pkg sh -c 'cat > shared_prefs/luma.xml'" <<'XML'
<map><string name="slot0">com.android.settings/com.android.settings.Settings</string></map>
XML
adb shell am start -W -n "$pkg/io.github.yukitoketekita.luma.MainActivity"
adb shell settings put secure enabled_accessibility_services "$pkg/io.github.yukitoketekita.luma.Light"
adb shell settings put secure accessibility_enabled 1
sleep 3
adb shell input tap 366 481
sleep 1
adb exec-out screencap -p > layouts/mixed.png
adb shell input tap 366 481
sleep 1
hover_bolt() {
  adb shell 'input motionevent DOWN 366 481; input motionevent MOVE 343 635; sleep 0.65'
}
hover_bolt
adb exec-out screencap -p > layouts/hover.png
adb shell input motionevent UP 343 635
sleep 1
adb shell dumpsys activity activities | grep -E 'mResumedActivity|topResumedActivity' | grep -F "$pkg"
hover_bolt
adb shell 'input motionevent MOVE 205 530; input motionevent UP 205 530'
sleep 1
adb shell dumpsys activity activities | grep -E 'mResumedActivity|topResumedActivity' | grep -i launcher
adb shell settings delete secure enabled_accessibility_services

# Check the actual editor after the mixed-menu tests on this disposable AVD.
adb shell am force-stop "$pkg"
adb shell "run-as $pkg sh -c 'cat > shared_prefs/luma.xml'" <<'XML'
<map><int name="ringMode" value="1"/></map>
XML
open_editor() {
  adb shell am start -W -n "$pkg/io.github.yukitoketekita.luma.MainActivity"
  sleep 1
  adb shell input tap 146 773
  sleep 1
}
tap_label() {
  adb shell uiautomator dump /sdcard/edit.xml >/dev/null
  adb exec-out cat /sdcard/edit.xml > layouts/edit.xml
  python3 - "$1" <<'PY'
import re,sys,subprocess,xml.etree.ElementTree as ET
key=sys.argv[1]
for v in ET.parse("layouts/edit.xml").iter("node"):
    if key not in (v.get("content-desc"),v.get("text")): continue
    a,b,c,d=map(int,re.findall(r'\d+',v.get("bounds")))
    assert v.get('enabled')=='true'
    subprocess.run(['adb','shell','input','tap',str((a+c)//2),str((b+d)//2)],check=True)
    break
else: raise AssertionError(key)
PY
  sleep .5
}
open_editor
tap_label 'Remove Recents'
tap_label 'Remove Notifications'
tap_label 'Remove Quick settings'
tap_label 'Move up Home'
tap_label 'Remove Back'
tap_label 'Add'
adb exec-out screencap -p > layouts/add-actions.png
tap_label 'Add Back'
adb shell am force-stop "$pkg"
open_editor
adb shell run-as "$pkg" cat shared_prefs/luma.xml | grep -F '>SHOT,HOME,BACK<'
adb exec-out screencap -p > layouts/custom.png
adb shell settings put secure enabled_accessibility_services "$pkg/io.github.yukitoketekita.luma.Light"
adb shell settings put secure accessibility_enabled 1
sleep 3
adb shell input tap 366 481
sleep 1
adb exec-out screencap -p > layouts/three.png
adb shell input tap 366 481
sleep 1
tap_label 'Remove Screenshot'
tap_label 'Remove Home'
tap_label 'Remove Back'
adb exec-out screencap -p > layouts/empty.png
tap_label 'Restore default actions'
adb shell run-as "$pkg" cat shared_prefs/luma.xml | grep -F '>SHOT,RECENTS,BACK,HOME,SHADE,QUICK<'
adb shell settings delete secure enabled_accessibility_services

# Exercise direct drag through Settings and check normalized portrait coordinates.
sleep 1
tap_label 'Gestures'
tap_label 'Swipe'
adb exec-out screencap -p > layouts/swipe-options.png
tap_label 'Move floating button'
adb exec-out screencap -p > layouts/direct-mode.png
adb shell settings put secure enabled_accessibility_services "$pkg/io.github.yukitoketekita.luma.Light"
adb shell settings put secure accessibility_enabled 1
sleep 3
check_center() {
  sleep 1
  adb exec-out run-as "$pkg" cat shared_prefs/luma.xml > layouts/position.xml
  python3 - "$1" "$2" <<'PY'
import sys,xml.etree.ElementTree as ET
p={i.get("name"): i.get("value") for i in ET.parse("layouts/position.xml").getroot()}
assert p["gesture3"]=="10"
x,y=float(p["pos1X"])*350+20,float(p["pos1"])*844
print("Saved position",x,y)
assert abs(x-int(sys.argv[1]))<5 and abs(y-int(sys.argv[2]))<5
PY
}
adb shell input swipe 366 481 112 320 320
check_center 112 320
adb exec-out screencap -p > layouts/moved.png
adb shell 'input motionevent DOWN 112 320; sleep 0.8; input motionevent MOVE 240 430; input motionevent UP 240 430'
check_center 240 430
adb shell settings delete secure enabled_accessibility_services
sleep 2
adb shell settings put secure enabled_accessibility_services "$pkg/io.github.yukitoketekita.luma.Light"
adb shell settings put secure accessibility_enabled 1
sleep 3
adb exec-out screencap -p > layouts/repositioned.png
adb shell input tap 240 430
sleep 1
adb exec-out screencap -p > layouts/drag-tap.png
adb shell settings delete secure enabled_accessibility_services
