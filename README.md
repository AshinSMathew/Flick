<p align="center">
  <img src="assets/icon.png" width="88" height="88" alt="Scroll Meter app icon">
</p>

<h1 align="center">Scroll Meter</h1>

<p align="center">Every scroll counts.</p>

<p align="center">
  <a href="https://github.com/AshinSMathew/ScrollMeter/releases/latest/download/ScrollMeter.apk"><strong>Download APK</strong></a>
  · <a href="https://github.com/AshinSMathew/ScrollMeter/releases/latest">Release notes</a>
  · Android 8.0+
</p>

Scroll Meter estimates how far you scroll in Instagram, YouTube, Facebook and Facebook Lite. A draggable counter shows your daily total as you switch apps. Open the dashboard to compare apps, review your history and set daily limits.

<p align="center">
  <img src="assets/scroll-meter.gif" width="704" alt="Scroll Meter demo showing the floating counter rising from 12.80 m to 13.85 m across three apps, followed by the dashboard and weekly history">
  <br>
  <em>Simulated demonstration with example distances.</em>
</p>

## Getting started

1. [Download the latest APK](https://github.com/AshinSMathew/ScrollMeter/releases/latest/download/ScrollMeter.apk) and open it on your Android device.
2. If Android prompts you, allow your browser or file manager to install apps from this source.
3. Open Scroll Meter and follow the setup instructions to enable its accessibility service.
4. Choose which installed apps to track. You can select Facebook and Facebook Lite independently.
5. Tap the distance ring on **Home** to set overall and per-app limits. Allow notifications if you want alerts.

Use **Settings → Floating widget** to show or hide the counter. Drag it to reposition it over a supported app.

## How measurement works

Scroll Meter uses numerical scroll events from Android to estimate how far content moves across the screen. For supported full-screen feeds, a completed page change counts as approximately one usable screen height. Results depend on the events each app provides.

## Privacy

Tracking works offline without an account. Statistics and preferences stay on your device and are excluded from Android backups. Scroll Meter does not read screen contents or send scrolling data to GitHub.

Only update checks and APK downloads use the internet. GitHub receives standard connection information, including your IP address.

## Updates

Release builds check for updates when you open the app, at most once every 24 hours after a successful check. Go to **Settings → Software update** to check manually or turn off automatic checks. Scroll Meter verifies the downloaded APK before Android asks you to confirm installation.

### Try an update without USB

Use a spare Android device with no Scroll Meter installation. A debug build uses a different signing key and uninstalling it erases its local data.

1. Install the [signed 1.0.0 APK](https://github.com/AshinSMathew/ScrollMeter/releases/download/v1.0.0/ScrollMeter.apk) from the phone browser. Finish setup and record a daily total and a setting.
2. Open **Settings → Software update → Check for updates**. If the prompt appears automatically, choose **Remind me later** first.
3. Select **Download and install**. If prompted, allow Scroll Meter to install apps from this source. Return to Scroll Meter, tap **Install** and confirm **Update** in Android.
4. Reopen Scroll Meter. Confirm the new version, saved totals and settings. Check again to confirm it reports the latest version.

## Development

Install Git, JDK 17, Android SDK Platform 35 and Android SDK Platform-Tools. Connect your phone over USB, enable USB debugging and authorize the computer.

### Build and install

Run in PowerShell using the default Windows Android SDK location.

```powershell
git clone https://github.com/AshinSMathew/ScrollMeter.git
cd ScrollMeter\android
.\gradlew.bat :app:assembleDebug
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
& $adb install --no-streaming -r .\app\build\outputs\apk\debug\app-debug.apk
```

Open Scroll Meter from your phone’s app list.

### Update a debug installation

After changing the source, run these commands from the `android` directory.

```powershell
.\gradlew.bat :app:assembleDebug
& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" install --no-streaming -r .\app\build\outputs\apk\debug\app-debug.apk
```

Android requires the same signing key for an in-place update. Switching between debug and release builds can require uninstalling the app, which erases local data.

### Tests and lint

```powershell
.\gradlew.bat :app:testDebugUnitTest :app:lintDebug
```

To prepare a signed APK and its update metadata, run [prepare-release.ps1](prepare-release.ps1) from the repository root with your private release keystore.

### Publish an Android update

Install GitHub CLI with `winget install --id GitHub.cli --exact`, reopen PowerShell and run `gh auth login --hostname github.com` with an account that can publish releases to AshinSMathew/ScrollMeter.

1. Set `versionName` and `versionCode` yourself in `android/app/build.gradle.kts`. You can keep the same name for a small fix. The code must exceed the one in the latest release's `update.json`.
2. Edit `release-notes.txt`. Commit and push the intended source before creating a new version tag. The script uses local HEAD for new tags and never pushes commits.
3. Run `.\prepare-release.ps1 -Publish` from the repository root and enter the original keystore password. Without `-Publish`, the script only prepares local files.

Publishing requires an existing latest release with valid update metadata. For the same version it replaces `ScrollMeter.apk` first and then `update.json`, keeping the existing tag and GitHub release description. A new version creates a new latest release. The script checks both SHA-256 hashes against GitHub.

Replacement uses `gh release upload --clobber`, which deletes each old asset before uploading its replacement. If interrupted, check both files on GitHub. If metadata is missing, restore the matching generated `update.json` from `android/app/build/outputs/github/v<version>` after verifying the APK hash.
