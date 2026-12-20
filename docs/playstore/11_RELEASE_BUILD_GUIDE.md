# Release build guide | 19 December 2026

## Local release build

Use JDK 17 and Android SDK platform/build tools 36. Set JAVA_HOME to the actual installed JDK. In PowerShell:

```powershell
$env:JAVA_HOME = 'C:\Program Files\Eclipse Adoptium\jdk-17'
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
cd android
.gradlew.bat clean test lintRelease bundleRelease
```

Set JAVA_HOME to your own JDK folder. Confirm `bundleRelease` succeeds. The current bundle is unsigned because no production signing key was configured. Do not publish it.

## Preserve upgrade identity

The installed app ID remains `in.ashinsabu.flick`, version 1.4.0 / code 13. The publicly distributed version checked during this audit is code 12. Its APK certificate SHA-256 is `6b49d00efda1e7aab53ab65dc5d65de8b3eaaa4ad6bba243d9acdcc62467b7c2`. Obtain the original private key securely and confirm it is the certificate you intend to use with Play. Do not regenerate or commit it.

Configure the existing release properties securely in the build environment: `SCROLL_STORE_FILE`, `SCROLL_STORE_PASSWORD`, `SCROLL_KEY_ALIAS`, `SCROLL_KEY_PASSWORD`. Keep them out of source control and logs. Play App Signing uses a separate upload key. Follow Play Console's current import options to retain the existing installed-app signature. If that private key is lost, existing APK users may need an uninstall, which erases local data. Stop and resolve migration before publication.

CI currently signs legacy standalone APKs with a separate GitHub secret. That is not the Play signing identity. Update protected CI secrets and checks separately if Play bundle generation moves to CI. Increment versionCode above every internal, closed and production track.

## Release checklist

- Read [migration](12_APK_TO_PLAY_MIGRATION.md), verify package, certificate and existing user data on a physical device.
- Configure the private signing environment after confirming the old key. Produce and verify a signed AAB. Keep the mapping file for the exact bundle.
- Verify Supabase schema version and policy in a staging project. Back up first. Existing installs should apply the CIRCLE WINNER UPGRADE block and then run the SQL from the `GLOBAL UPGRADE` marker through EOF after the existing Friends Circle schema. New installs can execute the full file. Validate behavior through the same anon REST role. A SQL change requires a separately reviewed backup and rollback plan. Do not run against production as part of this build.
- Host the privacy policy and account deletion page on stable public HTTPS pages. The email provided is ashinsabu005@gmail.com. Developer identity: Ashin Sabu Mathew. No live URL or public legal entity information was supplied.
- Complete Play declarations, accessibility review recording, genuine screenshots and app metadata using [08](08_PLAY_CONSOLE_CHECKLIST.md) and [05](05_ACCESSIBILITY_DECLARATION.md). App support email must be monitored. Have a person review user reports.
- Test migration, sync recovery and deletion from a released prior APK on a clean physical device. Test notifications on supported API levels. Review actual device/network traces for privacy. Do not use seed statistics.

## Evidence in this audit

- [PASS] JDK 17 with Gradle 8.11.1. AGP 8.10.1. compile/target 36; min 26.
- [PASS] `test`, `lintRelease`, `assembleRelease`, `bundleRelease` exit zero.
- [PASS] Release bundle generated at `android/app/build/outputs/bundle/release/app-release.aab`.
- [PASS] Local bundletool validation. Configuration requests 16 KB alignment. 80 generated APKs pass ZIP 16 KB alignment validation.
- [PASS] Inspected release manifest target 36 and included permissions. No external APK installer/update code detected in DEX scan. R8 and resource shrinking enabled.
- [PASS] Eight native libraries in arm64, armv7, x86 and x86_64 inspected. PT_LOAD alignments are at least 16 KB.
- [PASS] Policy text embedded as app asset. Release bundle has about 2.6 MB DEX and 4.8 MB total.
- [UNTESTED] No production-signed artifact, Play-generated download, upload verification, real-device migration, UI automation or tablet verification. No physical USB device connected.
- [MANUAL] Android 17 emulator booted, but adb could not create its user .android state under the current file sandbox. Emulator installation and runtime tests were blocked.
