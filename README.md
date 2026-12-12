<p align="center">
  <img src="assets/icon.png" width="104" height="104" alt="Scroll Meter app icon">
</p>

<h1 align="center">Scroll Meter</h1>

Scroll Meter measures scrolling distance in Instagram and YouTube. View daily and app-specific totals, set distance limits, and keep a floating counter visible while you use a supported app. Statistics and settings are stored on your device.

## Download

[Download the latest debug APK](https://github.com/AshinSMathew/ScrollMeter/raw/main/android/app/build/outputs/apk/debug/app-debug.apk)

The APK is a debug build for personal use. It supports Android 8.0 and later.

## Install on Android

1. Download the APK on your phone.
2. Open it and allow your browser or file manager to install unknown apps if Android asks.
3. Open Scroll Meter and follow setup to enable its Accessibility Service.
4. Select Instagram, YouTube, or both. Enable notifications if you want alerts when a distance limit is exceeded.

Accessibility access is required to receive scrolling events. Scroll Meter uses app identifiers and numerical scroll data to calculate distance. It does not read window contents. Measurement coverage depends on the events provided by each app.

## Build and install with USB debugging

Clone the repository and open PowerShell in the project directory. Install JDK 17 and Android SDK Platform 35, and enable USB debugging on your phone.

```powershell
git clone https://github.com/AshinSMathew/ScrollMeter.git
cd ScrollMeter\android
.gradlew.bat :app:assembleDebug
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
& $adb install --no-streaming -r .\app\build\outputs\apk\debug\app-debug.apk
```

To build and install later changes, run these commands from the `android` directory:

```powershell
.gradlew.bat :app:assembleDebug
& $adb install --no-streaming -r .\app\build\outputs\apk\debug\app-debug.apk
```

Gradle creates the APK at `app/build/outputs/apk/debug/app-debug.apk`. To launch it from the phone, open Scroll Meter from the app list.

## Project checks

```powershell
.gradlew.bat :app:testDebugUnitTest :app:lintDebug
```

## Privacy

Scroll Meter stores statistics and settings locally. It has no analytics or cloud storage and does not request Internet access. Data is excluded from Android backup.
