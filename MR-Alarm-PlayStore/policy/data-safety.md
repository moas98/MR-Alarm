# Play Console: Data safety form answers

Play Console path: **Policy and programs > App content > Data safety**.

| Question | Answer |
|---|---|
| Does your app collect or share any of the required user data types? | **No** |
| Is all of the user data collected by your app encrypted in transit? | Not applicable (no data is collected or transmitted) |
| Do you provide a way for users to request that their data is deleted? | Not applicable (no data is collected) |
| Privacy policy URL | The public URL where you host `privacy-policy.html` |

## Why the answer is "No"
- The app has no `INTERNET` permission, no accounts, no ads and no analytics or third-party SDKs.
- Alarms, cities, timer state and imported songs are stored only in the app's private storage on the device.
- Data that stays on the device and is never sent to you or a third party is not "collected" for this form.
- Android Auto Backup (`android:allowBackup="true"`) is an operating-system feature that sends data to the user's own Google account. If you want the form to be even simpler, set `android:allowBackup="false"` in `AndroidManifest.xml`.

Keep this answer true: if you ever add analytics, crash reporting or ads, update this form and the privacy policy first.
