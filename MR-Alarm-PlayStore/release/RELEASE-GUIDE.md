# Release guide: from the project to Google Play

Requirements below were checked against Google's pages on 6 December 2026. Policies change, so confirm in Play Console.

## 1. Before you build
- `targetSdk` is **36**. Google requires new apps and updates to target Android 16 (API 36) from 31 August 2026, so the project already meets it.
- `versionCode` must go up with **every** upload (the project is at 4, `versionName` 1.3).
- Open **Settings > Alarm reliability** in the app and run **Test alarm screen** on a real phone. Lock the phone and check that the alarm screen opens.

## 2. Create the upload key (once, then back it up)
```powershell
# Windows PowerShell (keytool comes with Android Studio)
& "C:\Program Files\Android\Android Studio\jbr\bin\keytool.exe" -genkeypair -v `
  -keystore mr-alarm.jks -alias mralarm -keyalg RSA -keysize 2048 -validity 10000
```
Create `keystore.properties` next to `settings.gradle.kts`:
```
storeFile=mr-alarm.jks
storePassword=YOUR_PASSWORD
keyAlias=mralarm
keyPassword=YOUR_PASSWORD
```
Keep `mr-alarm.jks` and the passwords in a safe place. Never commit them (the `.gitignore` already excludes them).

## 3. Test the release build (R8 is on)
```powershell
.\gradlew.bat assembleRelease
adb install -r app\build\outputs\apk\release\app-release.apk
```
Check: alarm rings, ring screen opens, snooze, timer notification, song alarm.

## 4. Build the Android App Bundle (Play requires .aab)
```powershell
.\gradlew.bat bundleRelease
# result: app\build\outputs\bundle\release\app-release.aab
```

## 5. Create the app in Play Console
1. **Create app:** name `MR Alarm and Clock`, English (US), App, Free, accept the declarations.
2. **Play App Signing:** keep the default (Google holds the app signing key; you keep the upload key).
3. Fill **Main store listing** with the files from `listing/` and `graphics/`, screenshots from `screenshots/phone/` (see `listing/store-listing.md`).
4. Fill **App content**: privacy policy URL, ads, app access, content rating, target audience, data safety, and the special declarations (see `policy/`).
5. Upload `app-release.aab` to **Internal testing** first, install from the Play link and test again. Play-installed alarm apps get full-screen notification permission automatically on Android 14+.

## 6. Closed testing requirement for new personal accounts
If your personal developer account was created after 13 November 2023, Google requires a **closed test with at least 12 testers who stay opted in for 14 days in a row** before you can apply for production access. Start this early: invite 12+ people (friends, family) by email or a Google Group, then apply for production in Play Console when the 14 days are complete. Organization accounts are not subject to this rule.

## 7. Go to production
- Create a **Production** release with the same (or a newer) bundle, add release notes from `listing/en-US/whats-new.txt` and `listing/ar/whats-new.txt`.
- Use a **staged rollout** (for example 20%) and watch Android vitals and crashes before going to 100%.
- Complete **developer identity verification** if Play Console asks for it.

## 8. After release
- Read the **pre-launch report** and Android vitals in Play Console.
- For each update: raise `versionCode`, build a new `.aab`, add release notes.
