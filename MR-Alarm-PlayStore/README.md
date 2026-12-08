# MR Alarm and Clock: Google Play publishing kit

Everything needed to fill in the Google Play Console for the app.

```
graphics/        app-icon-512.png, feature-graphic-1024x500.png, source/ (editable SVG files)
screenshots/     phone/01..08 (1080x1920 PNG) + alt-text.txt
listing/         en-US/ and ar/ (title, short + full description, what's new), store-listing.md
policy/          privacy-policy (.md and .html), data-safety, permissions-declarations, content-rating
release/         RELEASE-GUIDE.md, real-screenshot capture scripts, fit_screenshots.py
```

## Start here
1. Read `release/RELEASE-GUIDE.md` (build the `.aab`, signing, testing, rollout).
2. Fill `YOUR_NAME` and `YOUR_EMAIL@example.com` in `policy/privacy-policy.md` / `.html`, then host the HTML (GitHub Pages works) and keep the URL.
3. Paste text from `listing/` and upload files from `graphics/` and `screenshots/phone/` (`listing/store-listing.md` maps each file to its Play Console field).
4. Answer the **App content** forms using the files in `policy/`.

## Important notes
- **Screenshots are designs, not captures.** They were drawn from the app's layout (same colors, texts and controls) with a caption band. Google requires screenshots to reflect the real app, so before you publish, replace them with real captures if you can: run `release/capture-real-screenshots.ps1`, then `release/fit_screenshots.py`. Edit the captions in `graphics/source/*.svg` if you want to keep the marketing style.
- Sizes follow Google's current rules: icon 512x512 32-bit PNG, feature graphic 1024x500 without alpha, phone screenshots 1080x1920 without alpha (2 to 8 allowed).
- Tablet (7" / 10") screenshots are optional and are not included.
- Do not mention Samsung, Galaxy or One UI anywhere in the listing.
- A new personal developer account must run a closed test (12 testers, 14 days) before production access. Plan for it.
