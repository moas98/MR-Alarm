#!/usr/bin/env bash
# Capture real screenshots (macOS / Linux). Requires adb in PATH.
set -e
out="$(dirname "$0")/../screenshots/real"; mkdir -p "$out"
adb devices
adb shell settings put global sysui_demo_allowed 1
adb shell am broadcast -a com.android.systemui.demo -e command enter
adb shell am broadcast -a com.android.systemui.demo -e command clock -e hhmm 0705
adb shell am broadcast -a com.android.systemui.demo -e command battery -e level 100 -e plugged false
adb shell am broadcast -a com.android.systemui.demo -e command notifications -e visible false
for n in 01-alarms 02-looping-wheels 03-every-other-week 04-your-music 05-slide-to-dismiss 06-notifications 07-world-clock 08-timer; do
  read -r -p "Open the screen for '$n', then press Enter " _
  adb exec-out screencap -p > "$out/$n.png"; echo "saved $n.png"
done
adb shell am broadcast -a com.android.systemui.demo -e command exit
echo "Done. Next: python3 fit_screenshots.py"
