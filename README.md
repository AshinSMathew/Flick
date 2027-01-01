<p align="center">
  <img src="android/app/src/main/res/mipmap-nodpi/ic_launcher.png" width="88" height="88" alt="Flick app icon">
</p>

<h1 align="center">Flick</h1>

<p align="center">Every scroll counts.</p>

<p align="center">
  <a href="https://github.com/AshinSMathew/Flick/releases/latest"><strong>Download APK</strong></a>
  · Android 8.0+
</p>

Flick measures how far you scroll across your favorite Android apps. Follow your distance with a floating counter, set daily limits, and compare weekly totals with friends.

<p align="center">
  <img src="assets/flick.gif" width="704" alt="Flick demo showing the floating counter rising from 12.80 m to 13.85 m across three apps, followed by the dashboard and weekly history">
  <br>
  <em>Simulated demonstration with example distances.</em>
</p>

## Using Flick

Closed testers should install updates through their Play testing invitation. For a standalone APK, download the APK from the [latest release](https://github.com/AshinSMathew/Flick/releases/latest) and open it on Android 8.0 (API 26) or newer. Updates require the same signing key. Uninstalling clears local history and membership keys.

Choose your name and city, enable Flick in Android accessibility settings and select apps to track. Allow notifications for reminders and announcements.

- **Tracking** estimates distance from numerical scroll events. Supported full-screen feeds such as Reels and Shorts count completed page changes in screen heights. Accuracy depends on the app.
- **Home and history** show daily, weekly and per-app totals. Tap the Home ring to set daily limits. Drag the floating counter to reposition it and adjust its appearance in Settings.
- **Scroll Journey** maps lifetime distance along roads from your selected city. Place search, new map tiles and route downloads need a connection. Tracking and saved statistics work offline.
- **Circle and Global Leaderboard** share results through Supabase. Anyone with a circle's six-digit invite code can join. Completed days sync in the background and connectivity can delay uploads. Leave each competition and let removal finish online before uninstalling.

### Weekly results and privacy

Circle uploads are scheduled for local midnight. The first upload includes the full day you joined. After Saturday, the first check with all Saturday scores available closes the week. From Monday 00:00 UTC, missing scores no longer delay the result. Ties go to the first username alphabetically. Global rankings use UTC weeks and finalize separately.

Flick uses accessibility event measurements without requesting screen contents. Local tracking needs no account. Social features send profile details and distance totals to Supabase. Clearing app data loses the local membership keys. City search sends queries to Photon. Map and routing requests depend on the places displayed.

## Build locally

Install Git, JDK 17, Android SDK platform 36 and platform tools. Set the SDK path in Android Studio or `android/local.properties`. Connect a device with USB debugging enabled or start an emulator.

```sh
git clone https://github.com/AshinSMathew/Flick.git
cd Flick/android
sh gradlew :app:installDebug
adb shell am start -n in.ashinsabu.flick.debug/in.ashinsabu.flick.MainActivity
```

On Windows use `.\gradlew.bat :app:installDebug`. Debug installs alongside the production app (`in.ashinsabu.flick`). From the same directory run `sh gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug` to validate changes.

## Configuration

Keep local settings and signing files out of Git. Preserve existing entries in `android/local.properties`.

| Integration | Setup |
| --- | --- |
| Firebase Cloud Messaging | Optional. Place your Firebase client configuration in `android/app/google-services.json`. Include the production package and register the debug package for debug messaging. Announcements use the `flick_announcements` topic. |
| AdMob and UMP | Debug uses test ads. Release builds require matching `ADMOB_APP_ID` and `ADMOB_BANNER_ID` in local.properties. Configure consent messages in AdMob. |
| Supabase | Optional for local tracking. For social features, review and apply [the schema](supabase/friend_circle.sql) to your own development project. Set `SUPABASE_URL` and `SUPABASE_PUBLISHABLE_KEY` using a publishable client key. Never embed a service role key. |
| Journey | Photon defaults to `https://photon.komoot.io`. Override with `FLICK_PHOTON_URL`. Leave `FLICK_OSRM_URL` empty for local routing with Overture road tiles or supply an HTTPS OSRM base URL. MapLibre displays OpenFreeMap tiles. |

Supabase and routing settings also accept Gradle properties. Local values take priority. For signed releases provide `SCROLL_STORE_FILE`, `SCROLL_STORE_PASSWORD`, `SCROLL_KEY_ALIAS` and `SCROLL_KEY_PASSWORD` through the environment.

For a private OSRM instance, put a road extract named `roads.osm.pbf` in `android/routing/`. With Docker running, execute `sh routing/prepare.sh` from `android/`. The script serves the driving profile on localhost port 5000. Use an HTTPS endpoint reachable by the phone for `FLICK_OSRM_URL`.

The [release workflow](.github/workflows/release.yml) requires `GOOGLE_SERVICES_JSON`, both AdMob values, `SCROLL_KEYSTORE_BASE64` and `SCROLL_STORE_PASSWORD` as Actions secrets. It reads the Supabase settings and optional OSRM URL from Actions variables.
