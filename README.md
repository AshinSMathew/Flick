<p align="center">
  <img src="assets/icon.png" width="88" height="88" alt="Scroll Meter app icon">
</p>

<h1 align="center">Scroll Meter</h1>

<p align="center">Every scroll counts.</p>

<p align="center">
  <a href="https://github.com/AshinSMathew/ScrollMeter/releases/latest/download/ScrollMeter.apk"><strong>Download APK</strong></a>
  · Android 8.0+
</p>

Scroll Meter estimates how far you scroll in the apps you choose. A draggable counter shows your daily total as you switch apps. Select a day in **History** to see each app’s distance and share of that day’s total.

<p align="center">
  <img src="assets/scroll-meter.gif" width="704" alt="Scroll Meter demo showing the floating counter rising from 12.80 m to 13.85 m across three apps, followed by the dashboard and weekly history">
  <br>
  <em>Simulated demonstration with example distances.</em>
</p>

## Getting started

1. [Download the latest APK](https://github.com/AshinSMathew/ScrollMeter/releases/latest/download/ScrollMeter.apk) and open it on your Android device.
2. If Android prompts you, allow your browser or file manager to install apps from this source.
3. Open Scroll Meter and follow the setup instructions to enable its accessibility service.
4. Tap **Add apps to track**, search for apps, select them and tap **Save**. You can change your choices under **Settings → Tracking**. The picker lists apps Android makes available in your launcher, excluding Scroll Meter.
5. Tap the distance ring on **Home** to set an overall daily limit. Individual limits are available for Instagram, YouTube, Facebook and Facebook Lite. Allow notifications if you want alerts.

Use **Settings → Floating widget** to show or hide the counter. Drag it to reposition it over a supported app.

## How measurement works

Scroll Meter uses numerical scroll events from Android to estimate how far content moves across the screen. For supported full-screen feeds, a completed page change counts as approximately one usable screen height. Results depend on the events each app provides.

## Privacy

Tracking works offline without an account. Statistics and preferences stay on your device and are excluded from Android backups. Scroll Meter does not read screen contents or send scrolling data to GitHub.

The app connects to GitHub only to check for updates and download APKs. GitHub receives your IP address.

## Publishing an Android release

### One-time setup

Add two [Actions repository secrets](https://github.com/AshinSMathew/ScrollMeter/settings/secrets/actions) using **New repository secret**.

| Secret | Value |
| --- | --- |
| `SCROLL_KEYSTORE_BASE64` | Base64 of the original release keystore with alias `scrollmeter` |
| `SCROLL_STORE_PASSWORD` | Existing password shared by the keystore and signing key |

Run this in PowerShell to copy the first value, paste it directly into GitHub, then clear your clipboard. Treat the encoded value like the private key. Keep a secure backup of the original keystore outside the repository. Restrict release tag creation to trusted maintainers.

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("$HOME\ScrollMeterSigning\scroll-meter.p12")) | Set-Clipboard
```

### Publish

Update `release-notes.txt` with the in-app changelog (1–4000 characters). Commit and push your changes, including the workflow, before tagging the release commit. Replace the example with a version newer than the latest published release.

```sh
git tag v1.0.2
git push origin v1.0.2
```

[GitHub Actions](https://github.com/AshinSMathew/ScrollMeter/actions/workflows/release.yml) uses the tag for the release version and increments the build number from the latest published `update.json`. It tests, builds, signs and verifies the APK, then publishes `ScrollMeter.apk` and `update.json` together. No manual Gradle version edits, GitHub CLI or personal access token are needed. If signing fails, correct the secrets and rerun the failed job.
