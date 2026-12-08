# MR Alarm and Clock

<p>
  <strong>An Android alarm and clock app inspired by the Samsung Galaxy S25 Ultra Clock experience.</strong>
</p>

<p>
  <a href="https://github.com/moas98/MR-Alarm/releases/latest">
    <img src="https://img.shields.io/badge/Download-Latest%20APK-2ea44f?style=for-the-badge&logo=android&logoColor=white" alt="Download the latest APK">
  </a>
</p>

## Download

Get the newest Android APK from the [latest release](https://github.com/moas98/MR-Alarm/releases/latest).

> [!NOTE]
> Android may ask you to allow installation from unknown sources because this APK is distributed directly rather than through Google Play.

## Highlights

- **Alarm management** with live countdowns, rounded cards, quick toggles, and multi-alarm selection.
- **Samsung-inspired alarm editor** with looping 12/24-hour pickers and Cancel/Save actions.
- **Flexible schedules** for selected weekdays, once-only alarms, or every-other-week rings.
- **Custom alarm audio** using device tones, ringtones, alarm tones, or imported songs.
- **Reliable alarm experience** with snooze, vibration, upcoming/missed notifications, and full-screen ringing.
- **Complete clock tools** including World Clock, Stopwatch, and a persistent Timer.
- **Modern appearance** with AMOLED and light themes, One UI-inspired styling, haptics, and animations.
- **Adaptable settings** for 12-hour or 24-hour time across screens and notifications.

## Main screens

| Alarm | World Clock | Stopwatch | Timer |
| :--- | :--- | :--- | :--- |
| Create, edit, schedule, and manage alarms. | View analog clocks for cities around the world. | Run lap timing with a progress ring. | Start presets or custom timers that keep ringing. |

## Alarm reliability

On Android 14 and newer, devices can block full-screen alarm screens for apps installed from APK files.

Open **Settings → Alarm reliability** to review and enable:

- Notification access
- Full-screen alarm screen
- Exact alarms
- Unrestricted battery usage

Use **Test alarm screen** to verify the lock-screen experience. The test rings after 10 seconds.

## Requirements

- JDK 17
- Android SDK with `compileSdk 36`
- Android Studio or the included Gradle wrapper

## Build

### Debug APK

```bash
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

### Signed release APK

```bash
keytool -genkeypair -v \
  -keystore mr-alarm.jks \
  -alias mralarm \
  -keyalg RSA \
  -keysize 2048 \
  -validity 10000

cp keystore.properties.example keystore.properties
# Edit keystore.properties with your signing passwords.

./gradlew assembleRelease
```

The release APK is written to `app/build/outputs/apk/release/app-release.apk`.

`keystore.properties`, `local.properties`, and `*.jks` are ignored by Git. Never commit signing secrets.

## Permissions

The app requests the Android capabilities required for reliable alarms and timers:

- `SCHEDULE_EXACT_ALARM`
- `USE_EXACT_ALARM`
- `USE_FULL_SCREEN_INTENT`
- `WAKE_LOCK`
- `FOREGROUND_SERVICE`
- `FOREGROUND_SERVICE_MEDIA_PLAYBACK`
- `POST_NOTIFICATIONS`
- `RECEIVE_BOOT_COMPLETED`
- `VIBRATE`

## Project structure

```text
app/src/main/java/com/mr/alarmclock/
├── Alarm.kt          Alarm model, storage, scheduling, and next-ring logic
├── Notifications.kt  Upcoming, missed, ringing, and timer notifications
├── Receivers.kt      Alarm, skip, timer-action, and boot receivers
├── AlarmService.kt   Foreground ringing service and ring screen
├── AlarmScreen.kt    Alarm list and multi-select actions
├── AlarmEditor.kt    Full-screen alarm editor
├── Components.kt     Pickers, buttons, analog clock, and shared helpers
├── Clocks.kt         World Clock, Stopwatch, and Timer screens
├── Timer.kt          Persistent timer state and notification actions
├── Settings.kt       Time format and audio preference helpers
├── MainActivity.kt   Navigation and app-level actions
└── Theme.kt          One UI-inspired Material 3 theme
```

## Samsung battery settings

For the most reliable behavior on Samsung phones:

1. Set **Settings → Apps → MR Alarm → Battery** to **Unrestricted**.
2. Remove the app from any sleeping or deep-sleeping app list.
3. Allow full-screen notifications on Android 14 or newer.
