# Scroll Meter

How far did you scroll today?

Scroll Meter is a native Android app that estimates how much content you scroll in apps you enable and shows today’s distance in an accessibility overlay. Daily totals and preferences stay on the device.

## Build

Open the `android` directory in Android Studio with JDK 17 and Android SDK 35. The application supports Android 8.0 and later. The Gradle wrapper and dependencies require network access for the initial build. The installed app works offline.

```powershell
cd android
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

The debug APK is generated at `android/app/build/outputs/apk/debug/app-debug.apk`. The native project retains the application ID `com.anonymous.scrollmeter`. Native statistics begin with the new Room database.

## Measurement and compatibility

Scroll Meter measures reported vertical movement in enabled Instagram, YouTube, TikTok, and Facebook installs. Feed movement uses pixel deltas or comparable consecutive offsets. Confirmed adjacent changes in a recognizable vertical pager use the estimated usable viewport. To calibrate, measure the usable portrait height, excluding system bars and cutouts, and enter it under Settings → Measurement → Calibrate.

Pager and mirrored Shorts events settle after 280 ms of inactivity. On YouTube versions that mirror the list through parent views, the detector checks the return to the origin and uses the list’s reported pixel travel when page indices are unavailable. Continuous feed measurements update as events arrive.

App versions and devices expose different metadata. A screen may supply enough information only for pixel measurement, or too little to measure. Without window-content access, identical classes can also limit how reliably nested containers can be distinguished. Rapid pager swipes can merge into one event burst. TikTok and Facebook compatibility depends on their emitted metadata and still needs device verification.

The Expo source and original launcher assets remain available in Git immediately before their removal in commit `99c7d10`.

## Device checks

1. Install the debug APK, grant accessibility during onboarding, and select Instagram.
2. Open the home feed and scroll vertically in both directions. Confirm that the widget and dashboard agree. Try a horizontal carousel and verify that its horizontal travel adds nothing.
3. Open Reels. Check the reported measurement method in Settings. Try one complete swipe, a cancelled swipe, and a backward swipe. Use the diagnostic counters to identify limited metadata on that version.
4. Drag and expand the widget, then rotate the device. Check safe bounds, position persistence, pause/resume, and the hide control.
5. Switch to the launcher and other apps, open the notification shade, lock the device, and revoke accessibility. Verify that the widget hides and tracking stops while ineligible.
6. Repeat the checks in YouTube Shorts and its home feed, then in TikTok and Facebook. Confirm that disabled apps add no distance. Use the measurement method in diagnostics to distinguish reported pixels from confirmed page transitions.
7. Verify persistence after reopening, local-day rollover, and deletion after confirmation.
