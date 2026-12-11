# Scroll Meter

How far did you scroll today?

Scroll Meter is a native Android app that estimates how much content you scroll in apps you enable and shows today’s distance in an accessibility overlay. Daily totals and preferences stay on the device.

## Build

Open the `android` directory in Android Studio with JDK 17 and Android SDK 35. The application supports Android 8.0 and later. The Gradle wrapper and dependencies require network access for the initial build. The installed app works offline.

```powershell
cd android
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

The debug APK is generated at `android/app/build/outputs/apk/debug/app-debug.apk`. The native project retains the application ID `com.anonymous.scrollmeter`. The previous Expo implementation is archived in `legacy-expo`. Native statistics begin with the new Room database.

## Measurement and compatibility

Scroll Meter reads window and numerical scroll event metadata. It estimates the physical travel of vertical pixel deltas or successive comparable offsets. When a recognized vertical pager supplies usable page metadata, it measures adjacent page transitions in either direction and suppresses intermediate motion in that pager stream. The usable display height is an estimate. Manual calibration overrides the automatic portrait estimate.

Instagram, YouTube, both supported TikTok distributions, and Facebook are selectable when installed. Tracking coverage depends on the app version, surface, device, and Android version. Some surfaces expose only pixel metadata or emit no usable scroll metadata. Android can withhold foreground window changes for some transient windows. Debug builds show operational counters and the last accepted measurement so coverage can be verified on a device.

Package references: [Instagram](https://play.google.com/store/apps/details?id=com.instagram.android), [YouTube](https://play.google.com/store/apps/details?id=com.google.android.youtube), [TikTok](https://play.google.com/store/apps/details?id=com.zhiliaoapp.musically), [TikTok regional package reference](https://citizenlab.ca/wp-content/uploads/2025/12/Report137-TikTok.pdf), [Facebook](https://play.google.com/store/apps/details?id=com.facebook.katana).

## Device checks

1. Install the debug APK, grant accessibility during onboarding, and select Instagram.
2. Open the home feed and scroll vertically in both directions. Confirm that the widget and dashboard agree. Try a horizontal carousel and verify that its horizontal travel adds nothing.
3. Open Reels. Check the reported measurement method in Settings. Try one complete swipe, a cancelled swipe, and a backward swipe. Use the diagnostic counters to identify limited metadata on that version.
4. Drag and expand the widget, then rotate the device. Check safe bounds, position persistence, pause/resume, and the hide control.
5. Switch to the launcher and other apps, open the notification shade, lock the device, and revoke accessibility. Verify that the widget hides and tracking stops while ineligible.
6. Repeat the scrolling checks in YouTube, TikTok, and Facebook if installed. Confirm that a disabled app adds no distance.
7. Verify persistence after reopening, local-day rollover, and deletion after confirmation.
