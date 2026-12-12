# Publishing Scroll Meter

Run these commands in PowerShell from the project root. This process builds a signed APK and update metadata locally. Publishing is manual.

## 1. Create a private signing key once

Skip this step if you have already created the production key. Use JDK 17 and keep the keystore outside the repository. The following commands use the local JDK if present, otherwise the JDK on PATH.

```powershell
$keytool = ".\android\.gradle\toolchain\jdk-17.0.21.1+2\bin\keytool.exe"
if (!(Test-Path $keytool)) { $keytool = "keytool.exe" }
New-Item -ItemType Directory -Force "$HOME\ScrollMeterSigning" | Out-Null
& $keytool -genkeypair -keystore "$HOME\ScrollMeterSigning\scroll-meter.p12" -storetype PKCS12 -alias scrollmeter -keyalg RSA -keysize 4096 -validity 15000 -dname "CN=Scroll Meter"
```

Enter a long, unique password at the prompts. Store it in a password manager. Keep an encrypted offline backup of the .p12 file. Anyone with both can sign updates. Losing either can prevent future updates. Never upload the key, credentials or a debug APK. The historical debug key is exposed in Git history.

Keep the application ID `com.anonymous.scrollmeter` and the same release key for every version. Android cannot update a debug installation in place with a different signing key. Uninstalling clears its local data. Test the first production APK on a spare device if the original data matters.

## 2. Build and verify

The first release uses versionName `1.0.0` and versionCode `4`. For every subsequent release, edit both in `android/app/build.gradle.kts`. For example, use `1.0.1` and `5`. Edit `release-notes.txt` with the changes users should see.

Install Android SDK Platform 35 and Build Tools 35.0.0. Run the following command and enter the keystore password when prompted.

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\prepare-release.ps1
```

Only use the output after a successful build. Record the printed signer certificate SHA-256 fingerprint and compare it with every subsequent build. The script runs release unit tests, verifies the signature and generates two files in `android/app/build/outputs/github/v1.0.0/` for the first release.

- `ScrollMeter.apk` is the signed installer.
- `update.json` includes the version, notes, tag-specific APK URL, byte length and APK SHA-256 checksum.

Check the file hash independently if needed.

```powershell
Get-FileHash .\android\app\build\outputs\github\v1.0.0\ScrollMeter.apk -Algorithm SHA256
```

## 3. Publish on GitHub

1. Review the source changes. Commit and push the release source and notes to main. Keep the generated files out of Git.
2. Open [New release](https://github.com/AshinSMathew/ScrollMeter/releases/new). Create tag `v1.0.0` from the exact commit you built. Use the title **Scroll Meter 1.0.0** and paste the release notes.
3. Attach both generated files from the same folder without renaming them. Publish a stable release and mark it latest. Avoid drafts and prereleases for public updates.
4. After the repository is public, open [latest metadata](https://github.com/AshinSMathew/ScrollMeter/releases/latest/download/update.json) and [latest APK](https://github.com/AshinSMathew/ScrollMeter/releases/latest/download/ScrollMeter.apk) in a signed-out browser. Confirm the files download. Check Settings → Software update on the installed release.

## Subsequent releases

Repeat steps 2 and 3 using the new version, matching tag and freshly generated files. Use tags exactly in the form `vMAJOR.MINOR.PATCH`. Never replace an existing release in place. No update.json commit or GitHub token in the app is required.

The app checks GitHub's latest release when opened, up to once per 24 hours after a successful check. Manual checks bypass this interval. A higher versionCode triggers an optional update. A private repository cannot serve anonymous checks. The build property `scrollMeterUpdateUrl` overrides the default endpoint. Leave it unset for this workflow.

Before wider distribution, test an upgrade from the previous signed release. Verify the update dialog, cancellation, retry, Android installation confirmation, totals, history, calibration, limits and widget settings. If tracking disconnects, enable Scroll Meter again in Android accessibility settings.
