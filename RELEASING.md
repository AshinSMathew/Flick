# Publishing Scroll Meter APK updates

## Signing identity

Keep `com.anonymous.scrollmeter` and the same private signing key for every release. If you already distributed a privately signed build, use its original key. The historical debug keystore is public and unsafe for distribution. Debug builds support USB updates with their original key. Switching to a different signing key cannot preserve that installation in place. Uninstalling erases local data.

For a new signing identity, create a keystore once outside the repository with JDK 17. Use a strong password at the prompt.

```powershell
keytool -genkeypair -keystore "$HOME\scroll-meter.p12" -storetype PKCS12 -alias scrollmeter -keyalg RSA -keysize 4096 -validity 15000
```

Keep encrypted offline backups and store passwords separately in a password manager. Restrict access to the key. Never upload it. Losing it blocks future updates.

## Build

In `android/app/build.gradle.kts`, increase versionCode for each release and set versionName. Use a positive integer up to 2100000000 and a short version such as 2.1. The default metadata endpoint is `https://raw.githubusercontent.com/AshinSMathew/ScrollMeter/main/update.json`. To override it before building, set `scrollMeterUpdateUrl` in your user Gradle properties to a direct HTTPS JSON URL. Metadata redirects are disabled. Keep the URL public and free of secrets.

Run from `android` in a temporary PowerShell session. Close it after building. For keys with separate passwords, supply SCROLL_KEY_PASSWORD separately.

```powershell
$env:SCROLL_STORE_FILE = "$HOME\scroll-meter.p12"
$env:SCROLL_KEY_ALIAS = "scrollmeter"
$env:SCROLL_STORE_PASSWORD = [System.Net.NetworkCredential]::new("", (Read-Host "Keystore password" -AsSecureString)).Password
$env:SCROLL_KEY_PASSWORD = $env:SCROLL_STORE_PASSWORD
.\gradlew.bat --no-daemon :app:testReleaseUnitTest :app:assembleRelease
$apk = Get-Item .\app\build\outputs\apk\release\app-release.apk
& "$env:LOCALAPPDATA\Android\Sdk\build-tools\35.0.0\apksigner.bat" verify --print-certs $apk.FullName
(Get-FileHash $apk.FullName -Algorithm SHA256).Hash.ToLowerInvariant()
$apk.Length
```

Confirm the certificate fingerprint against your previous trusted build before distributing. Never publish a debug, unsigned or test-key APK.

## Publish

1. Test an in-place update on a spare device with a previous release. Record daily, historical and per-app totals, calibration, enabled apps, widget position, theme and limits. Install the signed upgrade without uninstalling. Confirm these values and onboarding are preserved. If tracking is disconnected, open Settings → Tracking → Open Accessibility Settings and enable Scroll Meter again.
2. Create a GitHub Release in AshinSMathew/ScrollMeter with a new tag such as v2.1. Attach the signed APK and publish the release. Use letters, digits, dots, underscores and hyphens for the tag and filename, starting with a letter or digit. The APK limit is 256 MiB.
3. Copy `update.example.json` to `update.json` at the repository root. Enter the exact APK versionCode and versionName, the public GitHub release asset download link, SHA-256, short plain-text changelog and byte length. Omit fileSizeBytes if unknown. Replace all placeholders. Use the stable GitHub download link, never a temporary redirected URL.
4. Commit the metadata to main after confirming the asset is publicly accessible. Check the raw endpoint and use Settings → Software update on an older signed installation. Verify cancellation, retry, source permission, installer confirmation and data retention. Existing versions without the updater require one manual compatible upgrade.

Automatic checks run when Scroll Meter opens, with a 24-hour interval after success. Dismissed versions remain available through manual checks. Downloads interrupted by process death restart on retry. Verified files are checked again before installation. No background polling or push service is used.
