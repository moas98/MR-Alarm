# MR Alarm and Clock

An Android alarm and clock app that follows the Samsung Galaxy S25 Ultra (One UI 7) Clock app closely. Built with Kotlin, Jetpack Compose and Material 3.

## Features
- **Alarm list** with a large title, live "Alarm in 6 hours 25 minutes" countdown, rounded cards, day letters, toggle switches, long-press to select and delete several alarms, and a top-right "+" and "⋮" menu.
- **Full-screen Add / Edit alarm page** (hides the bottom bar like Samsung) with a live countdown for the chosen time and Cancel / Save buttons.
- **Looping wheel pickers:** hours and minutes wrap around (23 → 00, 59 → 00). 12-hour mode has AM/PM on the left like Samsung; 24-hour mode is supported too.
- **Every other week repeat:** pick days, turn on "Every other week", and the alarm rings one week, skips the next, and repeats. Days are optional; with none selected the alarm rings once.
- **Alarm sound per alarm:** device default alarm tone, any ringtone/alarm tone from the phone, or any song from the device. **Snooze** per alarm: Off / 5 / 10 / 15 / 30 minutes. Vibration on/off.
- **Samsung-style notifications:** "Upcoming alarm" 15 minutes before an alarm (with Dismiss to skip just that ring), a ringing alarm with full-screen intent and Snooze / Dismiss, a "Missed alarm" notification, and a running-timer notification with live countdown plus Pause / Resume / Cancel.
- **Ring screen:** big clock, date, label, animated bell with sound waves, Snooze button and a slide-to-dismiss handle.
- **World Clock** with an analog clock, **Stopwatch** with a progress ring and laps, **Timer** with presets, +1:00, pause/resume (rings even when the app is closed).
- **Settings:** time format System / 12-hour / 24-hour (applies everywhere, including notifications).
- AMOLED black dark mode (`#000000`, cards `#171717`) and light mode, haptic feedback, spring animations throughout.
- New gradient adaptive launcher icon (clock face with "MR" monogram) plus a monochrome themed variant.

## Requirements
- JDK 17, Android SDK (compileSdk 36), Android Studio or the bundled Gradle wrapper

## Build
```bash
./gradlew assembleDebug        # -> app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### Signed release APK
```bash
keytool -genkeypair -v -keystore mr-alarm.jks -alias mralarm -keyalg RSA -keysize 2048 -validity 10000
cp keystore.properties.example keystore.properties   # then edit the passwords
./gradlew assembleRelease                            # -> app/build/outputs/apk/release/app-release.apk
```
`keystore.properties`, `local.properties` and `*.jks` are git-ignored. Never commit them.

## Permissions
`SCHEDULE_EXACT_ALARM` (Android 12L and below), `USE_EXACT_ALARM` (Android 13+), `USE_FULL_SCREEN_INTENT`, `WAKE_LOCK`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK`, `POST_NOTIFICATIONS`, `RECEIVE_BOOT_COMPLETED`, `VIBRATE`.

## Project structure
```
app/src/main/java/com/mr/alarmclock/
  Alarm.kt            alarm model, storage, next-ring logic (every-other-week, skip), AlarmManager scheduling
  Notifications.kt    channels + Upcoming / Missed / Timer notifications
  Receivers.kt        alarm, upcoming/skip, timer-action and boot receivers
  AlarmService.kt     foreground ringing service, ring screen, slide-to-dismiss
  AlarmScreen.kt      alarm list and cards
  AlarmEditor.kt      full-screen add/edit page
  Components.kt       looping wheel, pill buttons, analog clock, helpers
  Clocks.kt           World Clock, Stopwatch, Timer screens
  Timer.kt            persistent timer logic shared with notification buttons
  Settings.kt         time format preference, song import helpers
  MainActivity.kt     navigation, top actions, select mode, settings
  Theme.kt            One UI 7 inspired Material 3 theme
```

## Notes for Samsung phones
Set the app's battery usage to **Unrestricted** and remove it from "Sleeping apps" so alarms are never delayed. On Android 14+ also allow full-screen notifications for the app.
