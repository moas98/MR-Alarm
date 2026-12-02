# MR Alarm and Clock

An Android alarm and clock app inspired by the Samsung Galaxy S25 Ultra (One UI 7) Clock app, built with Kotlin, Jetpack Compose and Material 3.

## Features
- **Alarm** tab with a live countdown to the next alarm, toggle cards, `S M T W T F S` day pills, custom labels and a wheel time picker.
- **Every other week repeat:** pick days of the week, turn on "Every other week", and the alarm rings one week, skips the next, and repeats. Days are optional; with none selected the alarm rings once.
- **World Clock**, **Stopwatch** (with laps) and **Timer** (pause/resume, rings even when the app is closed).
- AMOLED black dark mode (`#000000`, cards `#171717`) and light mode, haptic feedback, spring tab transitions.
- Vector adaptive launcher icon: clock face with an "MR" monogram, plus a monochrome themed variant.
- Reliable ringing: `AlarmManager.setAlarmClock()`, a foreground service, a full-screen ring screen over the lock screen, Snooze (10 min), and re-arming after reboot or time/timezone change.

## Requirements
- JDK 17
- Android SDK: platform 35, build-tools 35.0.0
- Gradle 8.9 or Android Studio (Ladybug or newer)

## Build
```bash
# once, if you are not using Android Studio (it creates the wrapper for you)
gradle wrapper --gradle-version 8.9

# debug APK -> app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### Signed release APK
```bash
keytool -genkeypair -v -keystore mr-alarm.jks -alias mralarm -keyalg RSA -keysize 2048 -validity 10000
cp keystore.properties.example keystore.properties   # then edit the passwords
./gradlew assembleRelease                            # -> app/build/outputs/apk/release/app-release.apk
apksigner verify --verbose app/build/outputs/apk/release/app-release.apk
```
`keystore.properties` and `*.jks` are git-ignored. Never commit them.

## Permissions
`SCHEDULE_EXACT_ALARM` (Android 12L and below), `USE_EXACT_ALARM` (Android 13+), `USE_FULL_SCREEN_INTENT`, `WAKE_LOCK`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK`, `POST_NOTIFICATIONS`, `RECEIVE_BOOT_COMPLETED`, `VIBRATE`.

## Project structure
```
app/src/main/java/com/mr/alarmclock/
  Alarm.kt          alarm model, storage, next-ring logic (incl. every-other-week), AlarmManager scheduling
  Receivers.kt      AlarmReceiver (rings + re-arms), BootReceiver
  AlarmService.kt   foreground service (sound, vibration, notification) and the full-screen RingActivity
  AlarmScreen.kt    alarm list, editor bottom sheet, wheel picker
  Clocks.kt         World Clock, Stopwatch, Timer
  MainActivity.kt   permissions, bottom navigation
  Theme.kt          One UI 7 inspired Material 3 theme
app/src/main/res/   adaptive icon, themes, colors
```

## Notes for Samsung phones
Set the app's battery usage to **Unrestricted** and remove it from "Sleeping apps" so alarms are never delayed. On Android 14+ also allow full-screen notifications for the app.

## Troubleshooting
- **Gradle sync fails:** check that JDK 17 and SDK platform 35 are installed.
- **Alarm does not ring on time:** check the battery setting above and that exact alarms are allowed.
