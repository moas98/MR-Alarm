# Store listing fields (copy and paste into Play Console)

Play Console path: **Grow users > Store presence > Main store listing** (and **Custom store listings / Translations** for Arabic).

| Field | Value | Limit |
|---|---|---|
| App name | `MR Alarm and Clock` (`en-US/title.txt`) | 30 chars |
| Short description | `en-US/short-description.txt` | 80 chars |
| Full description | `en-US/full-description.txt` | 4000 chars |
| What's new (release notes) | `en-US/whats-new.txt` | 500 chars |
| Arabic listing | the same four files in `ar/` | same limits |
| App icon | `graphics/app-icon-512.png` | 512x512, 32-bit PNG, up to 1024 KB |
| Feature graphic | `graphics/feature-graphic-1024x500.png` | 1024x500, JPEG or 24-bit PNG, no alpha |
| Phone screenshots | `screenshots/phone/01..08` | 2 to 8 images, 320 to 3840 px per side, no alpha |

## Other settings
- **Default language:** English (United States). Add **Arabic** as a translation.
- **App or game:** App. **Free or paid:** Free (a free app cannot be switched to paid later).
- **Category:** Tools (alternative: Productivity).
- **Tags:** Alarm clock, Clock, Timer, Stopwatch (pick from the list Play offers).
- **Contact details:** email (required, public), website and phone (optional).
- **Privacy policy URL:** host `policy/privacy-policy.html` (for example with GitHub Pages) and paste the link.
- **Alt text for screenshots:** `screenshots/phone/alt-text.txt`.

## Rules to keep in mind
- Do **not** mention Samsung, Galaxy, One UI or other brands in the name, description or graphics. It can be rejected as impersonation or trademark misuse.
- Do **not** put promotional words such as "Best", "#1", "Top", "New" or "Free" in the feature graphic or icon.
- Screenshots must show the real app. The files in `screenshots/phone/` are designed from the app's layout; replace them with real device screenshots if you can (see `release/capture-real-screenshots.ps1`).
