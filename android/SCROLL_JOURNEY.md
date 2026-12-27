# Flick Scroll Journey

## User experience

Home shows a one-time starting place search if no origin is saved. Flick has no location permission or usable physical fix. It never infers a city from a country or an IP address. Later changes in Settings require confirmation. Replacing the origin regenerates the route and discovery history using the unchanged lifetime distance.

The map follows a lime navigation arrow. Drag or pinch to explore, tap a recent stop for its distance, or tap Recenter to resume following. The details button beside the title opens the full local discovery history. Story and square sharing still use the Android Sharesheet with a preview. By default the card uses Flick branding and hides all geographical information. Including cities draws a north-up trace of the actual virtual journey without fetching tiles for the export.

## Map and data

- [MapLibre Native Android](https://maplibre.org/maplibre-native/android/examples/getting-started/) 12.3.1 is the single new direct dependency. Its [Maven metadata](https://repo.maven.apache.org/maven2/org/maplibre/gl/android-sdk/12.3.1/android-sdk-12.3.1.pom) matches the Kotlin 2.0 toolchain. The current [MapLibre Compose release](https://maplibre.org/maplibre-compose/getting-started/) requires compile SDK 37.2. Flick uses SDK 36, so AndroidView hosts MapView.
- The style follows the Flick theme using OpenFreeMap [Positron](https://tiles.openfreemap.org/styles/positron) and [Dark](https://tiles.openfreemap.org/styles/dark). The app displays links to OpenFreeMap, OpenMapTiles and OpenStreetMap contributors. MapLibre handles its normal resource cache. Uncached tiles and styles require connectivity. No bulk download, key or routing server is used.
- The original offline place index was expanded with [GeoNames](https://www.geonames.org/export/) [cities500](https://download.geonames.org/export/dump/cities500.zip) and [administrative names](https://download.geonames.org/export/dump/admin1CodesASCII.txt) under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). The adapted SQLite database has 237,938 places in 246 countries and territories. It includes 10,982 populated-place sections and 601 populated localities. Place IDs 1–241 in the original import denote capitals. The search uses indexed normalized terms. Nearby queries use a latitude index and wrapped longitude bounds. Only compact result sets and 640 global hubs are materialized.
- Settlement types use GeoNames feature codes when available and population bands otherwise. These approximate size for proximity detection. Small settlements without population records and many hamlets are absent. Street labels and offline journey stops come from different datasets. No boundary entrance is inferred from a proximity hit.

## Movement and notifications

The existing accessibility service and Room transaction remain the sole distance source. The application-level collector listens for committed lifetime changes without a second service, listener, GPS or background map. Opening Home is unnecessary. DataStore retains the origin, seed, confirmed route, planned legs, discoveries and alert receipts. The legacy `#earth1` prefix remains readable to preserve old trips. Old saved stops keep their order. Previously reached stops have no invented timestamps or replayed alerts.

Candidate selection starts with local legs, scores turn angle, target distance, category, significance and new countries, then samples a weighted shortlist of up to five. The seed and leg number keep choices stable. Visited points are excluded. Two legs are normally available ahead. At 128 distinct points a return leg closes the circuit for bounded storage. Extreme totals reuse it without duplicate discoveries.

Road routing would require a separate routing graph or disclosing endpoints to another provider. Flick uses a 6,371.0088 km mean-radius sphere, cumulative micrometre offsets and spherical interpolation. Data beyond a waypoint continues into the next segment. The map splits the trail at the date line and clamps only the displayed latitude to the Web Mercator limit.

New legs are scanned in sections of up to 60 km. Projection onto each finite great-circle segment finds the closest approach. Thresholds are 450 m for small localities and neighbourhoods, 1 km for towns and municipalities and 3 km for cities and capitals. Nearby discoveries are spaced at least 500 m within each leg. Actual stops and nearby encounters are distinguished. Each record includes a coordinate-derived identifier, place details, cumulative distance, event kind, detection time where known and notification state.

Scroll Journey reuses the existing channel ID to keep system preferences. The default maximum is two notifications a day, adjustable from one to three with a four-hour cooldown. Grouped batches prioritize reached stops and then population. Denied or suppressed events stay silent. A compare-and-set reserves each batch before posting. A crash after reservation may suppress a notification. Posted means handed to Android, with no guarantee the user saw it. Notification taps select Home and focus the corresponding local record.

## Resources and privacy

Map initialization is gated by viewport visibility and lifecycle. Offscreen maps pause and stop. Native resources are destroyed on release. Low-RAM rendering is capped at 30 FPS and other devices at 60. Separate [GeoJSON sources](https://maplibre.org/maplibre-native/android/examples/geojson-guide/) hold completed legs, the changing leg, recent markers, origin and moving marker. Only newly recorded distance is interpolated. No timer advances virtual distance.

The SDK's location and Wi-Fi permissions are removed at manifest merge. Notification permission is reused. No journey information was added to Supabase. The [OpenFreeMap privacy policy](https://openfreemap.org/privacy/) describes IP addresses, headers and tile URLs. Tile coordinates can reveal the area viewed, including the vicinity of a manually selected home city. Before publishing, update the privacy notice to explain the provider and review [Google Play Data safety](https://support.google.com/googleplay/android-developer/answer/10787469?hl=en) for map-area and network metadata, as well as user-initiated card sharing. No policy, store declaration or release was published.

## Files

- Android app configuration and assets include `app/build.gradle.kts`, `AndroidManifest.xml`, `places.pack` and the new white phone and double-chevron vector `ic_notification_flick.xml`. The old generic notification vector was deleted.
- Updated `LimitNotifier.kt`, `GlobalBoard.kt`, `FriendCircle.kt` and `JourneyNotifier.kt`. These are the four notification builders. There is no existing permanent tracking notification or foreground service to update.
- Changed `FlickApp.kt`, `MainActivity.kt`, `data/Preferences.kt`, `journey/Route.kt` and `journey/PlaceSearch.kt`. Added `journey/Discoveries.kt` and `journey/Trail.kt`.
- Updated `ui/Flick.kt`, `ui/SetupAndSettings.kt`, `ui/JourneyOrigin.kt`, `ui/ScrollJourney.kt`, `ui/JourneyMap.kt` and `ui/JourneyShare.kt`. Added `ui/LiveMap.kt`. The former 3D renderer, texture and projection tests were removed. No separate globe package was installed.
- Updated `RouteTest.kt` and `JourneyUiTest.kt`.

## Physical-device checks still required

No device was attached. Verify daylight and dark map styles, marker readability, notification icon at status-bar size, action handling on cold and warm starts, pinching and vertical scrolling, slow connections and cache misses. Confirm background tracking with the widget hidden, midnight and weekly rollover, reboot, reduced motion, denied notifications, sharing to a test target, memory pressure, frame timing and battery use on representative devices.

## Build size

The debug APK on disk before the upgrade was 16,868,926 bytes. The new universal debug APK is 43,273,344 bytes, including 19,291,016 bytes of compressed MapLibre binaries across four ABIs and 10,718,201 bytes for the packaged worldwide database. Native library compression preserves the single-APK GitHub release workflow and saves download size at the cost of extracting the device's libraries during installation. Play delivery and installed sizes have not been measured.

## Verification

Java 21 and Gradle offline completed `:app:assembleDebug :app:testDebugUnitTest :app:lintDebug`. All 84 tests passed with no skips. Lint returned zero errors and 30 warnings, comprising 21 Kotlin extension suggestions, eight preferences for Timber logging from a transitive dependency and one API-level accessibility attribute warning. No unused resources were reported.

Tests cover spherical distance, interpolation, date-line geometry, extreme totals, seeded variation, route continuity across batches and restart, offline place search, migrated history, proximity thresholds, multiple arrivals, denied or disabled alerts, persistent deduplication, cooldown, daily caps, icon loading and share-card dimensions. Existing statistics, tracking and community suites passed. The SQLite integrity check passed. Both OpenFreeMap style endpoints returned valid styles. The APK manifest has no location or Wi-Fi permissions. Live native map rendering and system notification behavior still need hardware checks.
