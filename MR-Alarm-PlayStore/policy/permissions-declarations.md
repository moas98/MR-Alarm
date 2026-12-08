# Permissions and special declarations

Google Play may ask you to explain some of these in **Policy and programs > App content** (the exact form names can change, so follow what Play Console shows you). All text below is ready to paste.

## What the manifest declares
| Permission | Why it is needed |
|---|---|
| `SCHEDULE_EXACT_ALARM` (max SDK 32) and `USE_EXACT_ALARM` | Alarms and timers must ring at the exact minute the user chose. This is the core feature of an alarm clock app. |
| `USE_FULL_SCREEN_INTENT` | The ringing alarm opens a full-screen screen (time, Snooze, Dismiss) over the lock screen. |
| `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_MEDIA_PLAYBACK` | A foreground service plays the alarm sound while an alarm or timer rings. |
| `WAKE_LOCK` | Keeps the CPU/screen on long enough to play the alarm and show the alarm screen. |
| `POST_NOTIFICATIONS` | Ringing alarm, upcoming alarm, missed alarm and timer notifications. |
| `RECEIVE_BOOT_COMPLETED` | Sets alarms again after the phone restarts. |
| `VIBRATE` | Vibration while an alarm rings (optional per alarm). |

## Exact alarm declaration (USE_EXACT_ALARM)
- **Core functionality:** "Alarm clock or timer app".
- **Text:** "MR Alarm and Clock is an alarm clock, stopwatch and timer app. Its main purpose is to ring at the exact time the user sets. Alarms use AlarmManager.setAlarmClock() so they fire on time even in Doze mode. Inexact alarms would make the app unusable."

## Full-screen intent declaration (USE_FULL_SCREEN_INTENT)
- **Core purpose:** "Alarm".
- **Text:** "When an alarm rings, the app shows a full-screen alarm screen over the lock screen with the current time, a Snooze button and a Slide to dismiss control, like the built-in clock apps. The user sets the alarm themselves. The full-screen intent is used only when an alarm or timer rings."

## Foreground service declaration (mediaPlayback)
- **Type:** Media playback.
- **Text:** "The foreground service plays the user's chosen alarm sound (a ringtone or a song the user picked) in a loop and keeps the ringing notification with Snooze and Dismiss buttons until the user acts, or for at most 10 minutes. It runs only while an alarm or timer is ringing."
- **Video (if Play Console asks):** record about 30 seconds on a real device:
  1. Create an alarm 1 minute from now and choose a song.
  2. Lock the phone and wait. Show the alarm screen opening and the sound playing.
  3. Tap Snooze, then show the notification; finally slide to dismiss.
  4. Upload the screen recording as an unlisted YouTube link.

## Other app content answers
- **Ads:** No.
- **App access:** All functionality is available without logging in or special access.
- **Content rating:** see `content-rating-and-audience.md`.
- **Government app / news app / financial features / health features:** No.
