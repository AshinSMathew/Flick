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

## Install the APK

1. [Download the latest APK](https://github.com/AshinSMathew/ScrollMeter/releases/latest/download/ScrollMeter.apk) and open it on your Android device.
2. Tap **Install**, then open Scroll Meter.

## Clone and run from source

You'll need Git, JDK 17 and Android SDK 35 with `adb` on your PATH. Start an emulator or connect a phone with USB debugging enabled.

```sh
git clone https://github.com/AshinSMathew/ScrollMeter.git
cd ScrollMeter/android
sh gradlew installDebug
adb shell am start -n com.anonymous.scrollmeter/.MainActivity
```

On Windows, use `.\gradlew.bat installDebug` for the install step.

## Start tracking

1. Follow the setup prompts to enable Scroll Meter’s accessibility service.
2. Tap **Add apps to track**, choose your apps and tap **Save**.
3. Scroll in a selected app to see the floating counter. Drag it to move it.

Tap the ring on **Home** to set a daily limit. Manage apps and the floating widget in **Settings**.

## How measurement works

Scroll Meter uses numerical scroll events from Android to estimate how far content moves across the screen. For supported full-screen feeds, a completed page change counts as approximately one usable screen height. Results depend on the events each app provides.

## Privacy

Tracking works offline without an account. Statistics and preferences stay on your device and are excluded from Android backups. Scroll Meter does not read screen contents or send scrolling data to GitHub.

The app connects to GitHub only to check for updates and download APKs. GitHub receives your IP address.
