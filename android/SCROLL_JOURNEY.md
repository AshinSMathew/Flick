# Flick Scroll Journey

## User experience

Home shows a one-time starting place search if no origin is saved. Flick has no location permission or usable physical fix. It never infers a city from a country or an IP address. Later changes in Settings require confirmation. Replacing the origin regenerates the route and discovery history using the unchanged lifetime distance.

The map follows a lime navigation arrow. Drag or pinch to explore, tap a recent stop for its distance, or tap Recenter to resume following. The details button beside the title opens the full local discovery history. Story and square sharing still use the Android Sharesheet with a preview. By default the card uses Flick branding and hides all geographical information. Including cities draws a north-up trace of the actual virtual journey without fetching tiles for the export.

## Map and data

- [MapLibre Native Android](https://maplibre.org/maplibre-native/android/examples/getting-started/) 12.3.1 renders the map. Its [Maven metadata](https://repo.maven.apache.org/maven2/org/maplibre/gl/android-sdk/12.3.1/android-sdk-12.3.1.pom) matches the Kotlin 2.0 toolchain. The current [MapLibre Compose release](https://maplibre.org/maplibre-compose/getting-started/) requires compile SDK 37.2. Flick uses SDK 36, so AndroidView hosts MapView.
- The style follows the Flick theme using OpenFreeMap [Positron](https://tiles.openfreemap.org/styles/positron) and [Dark](https://tiles.openfreemap.org/styles/dark). The app displays links to OpenMapTiles and OpenStreetMap contributors. MapLibre handles its normal resource cache. Uncached tiles and styles require connectivity. The optional provider label and SDK link are hidden.
- The original offline place index was expanded with [GeoNames](https://www.geonames.org/export/) [cities500](https://download.geonames.org/export/dump/cities500.zip) and [administrative names](https://download.geonames.org/export/dump/admin1CodesASCII.txt) under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). The adapted SQLite database has 237,938 places in 246 countries and territories. It includes 10,982 populated-place sections and 601 populated localities. Place IDs 1–241 in the original import denote capitals. The search uses indexed normalized terms. Nearby queries use a latitude index and wrapped longitude bounds. Only compact result sets are materialized.
- Settlement types use GeoNames feature codes when available and population bands otherwise. These approximate size for proximity detection. Small settlements without population records and many hamlets are absent. Street labels and offline journey stops come from different datasets. No boundary entrance is inferred from a proximity hit.

## Movement and notifications

The existing accessibility service and Room transaction remain the sole distance source. The application-level collector listens for committed lifetime changes without a second service, listener, GPS or background map. Opening Home is unnecessary. DataStore retains the origin, seed, confirmed route, planned legs, discoveries and alert receipts. The first write atomically replaces a legacy route with its origin, seed, previous notification limits and separately labelled prior discoveries. Original straight lines never enter the road geometry. Distance up to the process or origin baseline stays silent. Old places cannot trigger new alerts. Newly selected origins are independent of lifetime totals.

## Default routing

The default debug and release builds need no key, account or private server. The Android client reads the [Overture transportation archive](https://docs.overturemaps.org/examples/overture-tiles/) from the public [AWS catalog](https://docs.overturemaps.org/getting-data/cloud-sources/). It lists available monthly releases and uses HTTPS byte ranges to fetch the PMTiles v3 root, relevant directory and zoom-14 tiles. It caches recent compressed ranges in memory. Only completed route geometry, upcoming road legs and discovery records persist. No global road database is shipped.

`journey/RoadTiles.kt` reads the index. `journey/Transport.kt` decodes connector IDs, segment shapes, access and class tags. `journey/LocalRouter.kt` builds a small directed graph. Shared connector IDs establish turns. The same segment can continue across tile seams. Merely crossing another road on screen does not join the roads. Seeded target towns guide the search and are never used as trail coordinates. A weighted Dijkstra search prefers major roads and forward progress. The implementation avoids service roads and restricted directions and conservatively isolates segments with turn restrictions. Only proximity to actual geometry creates a discovery.

This is a virtual road trace. The tiles are quantised and can differ slightly from the map style or a newer OSM edit. The result is unsuitable for driving directions. Conditional access, road closures and every possible turn rule are not modelled. Missing data or disconnected roads can stop extension. The public archive provides no availability guarantee. The app retains the last valid point and retries automatically with backoff or via Retry. It never draws a line across a missing section.

The initial observer uses the full Room lifetime value. A successful route write triggers the observer even without new scrolling. The map displays the lesser of cached geometry length and lifetime distance, with no separate progress counter. Binary search on WGS84 cumulative edge lengths locates the active edge. Only the last section updates on each frame. When less than 450 m of local geometry remains the background observer requests another leg. The initial and previously notified discoveries stay silent.

[Attribution](https://docs.overturemaps.org/attribution/) for transportation data is © OpenStreetMap contributors, Overture Maps Foundation under [ODbL](https://www.openstreetmap.org/copyright). The map keeps linked OpenMapTiles, OpenStreetMap and Overture credits inside its lower edge. Public map cards carry credits separately. Before release, disclose the AWS archive requests including IP and the area inferable from range requests. No physical device location or scrolling statistics are needed by the archive.

## Optional self-hosted OSRM

Only set `FLICK_OSRM_URL` when operating a private OSRM service and starting with compatible geometry. Keep it unset for on-device routing. A configured service receives the exact virtual endpoints. Switching providers mid-journey can prevent an exact join. For a private deployment, place a licensed OSM extract in `android/routing/roads.osm.pbf`, run `sh android/routing/prepare.sh`, supervise the service behind HTTPS and disable coordinate-bearing access logs. The Gradle property or GitHub Actions variable takes the base URL before `/route/v1/driving`. [OSRM driving steps](https://project-osrm.org/docs/v5.24.0/api/) are accepted only when they connect to prior geometry.

New legs are scanned in sections of about 8 km against indexed GeoNames candidates. Nearest approach includes both ends of every edge. Thresholds are 450 m for small places, 1 km for towns and municipalities and 3 km for cities. Proximity indicates a nearby settlement. Only exact coordinates count as reached.

Scroll Journey reuses the existing channel ID to keep system preferences. The default maximum is two notifications a day, adjustable from one to three with a four-hour cooldown. Grouped batches prioritize reached stops and then population. Denied or suppressed events stay silent. A compare-and-set reserves each batch before posting. A crash after reservation may suppress a notification. Posted means handed to Android, with no guarantee the user saw it. Notification taps select Home and focus the corresponding local record.

## Resources and privacy

Map initialization is gated by viewport visibility and lifecycle. Offscreen maps pause and stop. Native resources are destroyed on release. Low-RAM rendering is capped at 30 FPS and other devices at 60. Separate [GeoJSON sources](https://maplibre.org/maplibre-native/android/examples/geojson-guide/) hold completed legs, the changing leg, recent markers, origin and moving marker. Only newly recorded distance is interpolated. No timer advances virtual distance.

The SDK's location and Wi-Fi permissions are removed at manifest merge. Notification permission is reused. No journey information was added to Supabase. The [OpenFreeMap privacy policy](https://openfreemap.org/privacy/) describes IP addresses, headers and tile URLs. Tile coordinates can reveal the area viewed, including the vicinity of a manually selected home city. Before publishing, update the privacy notice to explain the provider and review [Google Play Data safety](https://support.google.com/googleplay/android-developer/answer/10787469?hl=en) for map-area and network metadata, as well as user-initiated card sharing. No policy, store declaration or release was published.

## History

The existing Room v4 date and package keys retain the current local Sunday and the two preceding weeks. The transaction rolls older detail into PreviousDistance once. ClosedDay supplies any surviving legacy totals and zero baselines for observed dates. Missing dates stay unknown. No retry totals are added to lifetime. Future-dated rows remain stored across time-zone changes and hidden until their date. Only the selected week is summarized. The dashboard and leaderboard keep their own time windows.

## Validation

Run `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug`. The Berlin fixtures contain two reduced [OSRM example responses from FOSSGIS](https://routing.openstreetmap.de/about.html) using public Berlin coordinates, © [OpenStreetMap contributors](https://www.openstreetmap.org/copyright), ODbL. They are only in test resources. [Fix the map](https://www.openstreetmap.org/fixthemap).

Verify both themes, manual gestures, recenter, street alignment, notification deep links, reduced motion, offline recovery, hidden-widget tracking, midnight rollover, reboot, frame timing and battery use on hardware. Confirm a cold start with a cached route produces no historical notifications.

## Change inventory

- Added `journey/RoadRouter.kt`, `journey/LocalRouter.kt`, `journey/RoadTiles.kt`, `journey/Transport.kt`, `routing/flick.lua`, `routing/prepare.sh` and routing file exclusions and line-ending rules. Updated the Gradle app configuration and release workflow to accept the routing base URL. There are no new Android dependencies or permissions.
- Updated `FlickApp.kt`, `JourneyNotifier.kt`, `data/Preferences.kt`, `journey/Route.kt`, `journey/Discoveries.kt`, `journey/PlaceSearch.kt` and `journey/Trail.kt` for route persistence, background arrivals and road geometry.
- Updated `ui/ScrollJourney.kt`, `ui/JourneyMap.kt`, `ui/LiveMap.kt` and `ui/JourneyShare.kt` for display, map credits and card traces.
- Updated `data/ScrollStats.kt`, `ui/DashboardData.kt`, `ui/Flick.kt` and `ui/History.kt` for local retention and day detail.
- Updated `RouteTest.kt` and `JourneyUiTest.kt`. Added `LocalRouterTest.kt`, the two-tile transport test fixture, `HistoryTest.kt`, `berlin-road.json` and `berlin-extension.json`.

## Road fix validation

`LocalRouterTest.kt` runs with a fixed Overture extract in `app/src/test/resources/transport` for repeatable tests. Set the environment variable `FLICK_TEST_LIVE=1` and run `./gradlew :app:testDebugUnitTest --tests "*LocalRouterTest" --rerun :app:testReleaseUnitTest --tests "*LocalRouterTest" --rerun` for a network check. Force the test task to rerun when changing the environment. The extract and its licence file are test resources only.
