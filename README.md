<p align="center">
  <img src="assets/icon.png" width="112" height="112" alt="Scroll Meter app icon">
</p>

<h1 align="center">Scroll Meter</h1>

Scroll Meter is an Android app that estimates the distance content travels as you scroll. A floating counter shows your daily total, and the dashboard breaks down distance by app.

## Getting started

1. Install Scroll Meter on a device running Android 8.0 or later.
2. Open the app and follow the setup prompts to enable the Scroll Meter accessibility service.
3. Select the installed apps you want to track. You can change your selection or pause tracking in Settings.

## Measurement

Scroll Meter uses the vertical movement reported by Android for continuous feeds. For confirmed page transitions, it credits one estimated usable screen height per page. Accuracy depends on the scroll events each app provides. Rapid swipes may register as a single transition.

To calibrate the estimate, measure the usable screen height in portrait orientation, excluding system bars and cutouts. Enter the measurement in centimetres under **Settings → Measurement → Calibrate**.

## Privacy

The accessibility service uses app identifiers and numerical scroll data. It does not request access to window contents. Statistics and preferences remain on the device.

## Build from source

The project requires JDK 17 and Android SDK Platform 35. Run the following commands from the repository root in PowerShell to build the debug APK, run unit tests and check Android lint.

```powershell
cd android
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

Gradle writes the APK to `android/app/build/outputs/apk/debug/app-debug.apk`.
