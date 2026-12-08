# Capture real screenshots from a phone (USB debugging) or an emulator.
# Usage:  .\capture-real-screenshots.ps1
# Requires adb in PATH (Android SDK platform-tools).

$out = Join-Path $PSScriptRoot "..\screenshots\real"
New-Item -ItemType Directory -Force $out | Out-Null
adb devices

# Clean status bar (demo mode): 7:05, full battery, no notifications
adb shell settings put global sysui_demo_allowed 1
adb shell am broadcast -a com.android.systemui.demo -e command enter
adb shell am broadcast -a com.android.systemui.demo -e command clock -e hhmm 0705
adb shell am broadcast -a com.android.systemui.demo -e command battery -e level 100 -e plugged false
adb shell am broadcast -a com.android.systemui.demo -e command network -e wifi show -e level 4
adb shell am broadcast -a com.android.systemui.demo -e command notifications -e visible false

$shots = @(
  "01-alarms", "02-looping-wheels", "03-every-other-week", "04-your-music",
  "05-slide-to-dismiss", "06-notifications", "07-world-clock", "08-timer"
)
foreach ($n in $shots) {
  Read-Host "Open the screen for '$n' on the phone, then press Enter"
  cmd /c "adb exec-out screencap -p > `"$out\$n.png`""
  Write-Host "saved $n.png"
}

adb shell am broadcast -a com.android.systemui.demo -e command exit
Write-Host "Done. Next: python fit_screenshots.py"
