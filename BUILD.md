# MR Alarm and Clock – build guide
Requirements: JDK 17, Android SDK (platform 35, build-tools 35.0.0), Gradle 8.9 (or Android Studio Ladybug+).

1. Open the folder in Android Studio (it creates the Gradle wrapper) OR run `gradle wrapper --gradle-version 8.9` once.
2. Debug APK:   ./gradlew assembleDebug    -> app/build/outputs/apk/debug/app-debug.apk
3. Install:     adb install -r app/build/outputs/apk/debug/app-debug.apk
4. Release:     keytool -genkeypair -v -keystore mr-alarm.jks -alias mralarm -keyalg RSA -keysize 2048 -validity 10000
                cp keystore.properties.example keystore.properties   (edit passwords)
                ./gradlew assembleRelease  -> app/build/outputs/apk/release/app-release.apk
