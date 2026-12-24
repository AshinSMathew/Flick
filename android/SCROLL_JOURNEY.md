# Flick • Scroll Journey

## What changed

Home shows “Select your starting city” until the user picks a city once. Search works offline. All onward stops are automatic and use the full lifetime distance. Home shows the globe, virtual position, lifetime total and one comparison. Tap the comparison to cycle through other relevant references. The globe icon next to the heading opens stop history and attribution. Settings → Journey starting point replaces Map licences. It lets people change the origin or allow city notifications.

### Distance and migration

The accessibility service already records accepted measurements independently of overlay visibility. The Room transaction adds each pending batch once, in micrometres, to the daily rows and the lifetime singleton. Week rollover moves old daily records into PreviousDistance without incrementing the singleton. A missing singleton is recovered from PreviousDistance plus remaining daily rows. ClosedDay is a retry cache and would double count those records. A failed batch remains pending for retry. A hard kill during the existing 900 ms write window can still lose uncommitted events. Missing history cannot be reconstructed.

DataStore retains the first city from the old saved trip. It discards the manual endpoint and baseline, saves the generated stop list atomically, and checks the expected previous value to avoid stale writes. Explicit origin changes recalculate from the same Room total. A display checkpoint only controls animation. Clearing local history clears the journey and checkpoint.

### Geography and route

- The existing offline [GeoNames](https://www.geonames.org/) extract is filtered, indexed and adapted under [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). The packaged SQLite index contains 81,999 places, 246 countries and territories and 135,216 lookup entries. Place IDs 1–241 are the dataset's capital group. Keep that ordering or update the classifier when rebuilding the asset. Continents are country groupings, so transcontinental countries and overseas territories have limitations.
- Nearby searches use a latitude and longitude index, split wrapped longitude ranges and rank results spherically. Search works offline with up to seven results, including aliases.
- The engine starts with a 45 km target and gradually increases it to 2,200 km. It scores candidates on log-distance error, turn angle relative to the incoming leg, population, capital status and new-country coverage. It excludes visited points. Stable database ordering resolves ties. For long legs it uses a bounded pool of 640 hubs.
- Haversine angles on a mean-radius sphere of 6,371.0088 km give cumulative micrometre offsets. Binary search finds the active leg. Cartesian spherical interpolation places the marker on its short arc. Only reached stops count toward country and continent history. The app makes no claims about intervening borders, waters or roads.
- Each saved route includes a future stop. Passing it extends the itinerary and reserves an arrival by compare-and-set. Every newly reached stop qualifies, including smaller towns. A batch crossing several stops groups them in one notification. Setup, migration, origin changes and denied notifications stay silent. At 128 distinct stops the next leg closes the circuit. Extreme totals reuse the circuit with a lap count, preserving distance and bounding storage. Repeat laps do not send new alerts.

### Rendering and sharing

The renderer uses orthographic ray intersections with a unit sphere, a compressed grayscale texture derived from Flick's existing public-domain [Natural Earth](https://www.naturalearthdata.com/) outlines, directional lighting and atmospheric shading. The same transform projects and clips densified great-circle trails. Small distances retain an accurate marker and distance label. The globe supports horizontal drag, pinch, marker inspection and recentering. Single-finger vertical swipes remain available to Home.

Compose starts rendering while visible and resumed. The background renderer conflates camera updates, lowers resolution during movement and on low-RAM devices, and reuses the last frame when stationary. The initial reveal lasts 1,250 ms and later transitions 850 ms with animator settings respected. Failure leaves Home and the distance text available.

The preview renders either 1080 × 1920 or 1080 × 1080. Hidden mode removes the route object before drawing, including camera focus and markers. Showing cities includes a city-level virtual journey. The native Sharesheet receives a temporary read grant to that PNG only. Images are in the app cache, with files older than a day pruned on the next export. Nothing is published automatically.

### Comparisons

Reference records in `journey/Equivalent.kt` distinguish height, elevation, length, circumference, spherical city distance and average orbital distance. Ranking favours simple multiples and penalizes very small fractions. Examples of source material include [World Athletics](https://worldathletics.org/disciplines/middle-long-distance/marathon), [World Aquatics](https://www.worldaquatics.com/sites/default/files/fina_swimming_pool_certificate_for_og_wc_february_2020_1.pdf), [SETE](https://www.toureiffel.paris/fr/le-monument/chiffres-cle), [Emaar](https://www.burjkhalifa.ae/en/assets/FACT-SHEET.pdf), [National Park Service](https://home.nps.gov/stli/learn/statue-of-liberty-facts.htm), [Nepal Department of Tourism](https://www.tourismdepartment.gov.np/files/statistics/46.pdf), [UNESCO](https://whc.unesco.org/en/list/403/) and [NASA](https://science.nasa.gov/moon/facts/).

## Privacy and release review

Scroll Journey requests no location permission and never reads the device location. The city picker searches the bundled index offline. No new package or Supabase change was added. Existing notification permission and channel are reused. City names, route markers and geographic focus are hidden by default on shared cards. Users can include them before sharing through Android. The website and Play Console were not changed.

## File inventory under android/app/src

- Added `main/java/in/ashinsabu/flick/journey/Equivalent.kt`, `ui/Earth.kt`, `ui/JourneyShare.kt`, `main/assets/journey/earth.webp` and `main/res/xml/journey_paths.xml`.
- Updated `main/AndroidManifest.xml`, `main/assets/journey/places.pack`, `JourneyNotifier.kt`, `data/Preferences.kt`, `data/ScrollStats.kt`, `journey/PlaceSearch.kt`, `journey/Route.kt`, `ui/JourneyMap.kt`, `ui/JourneyOrigin.kt`, `ui/ScrollJourney.kt` and `ui/SetupAndSettings.kt`.
- Removed `journey/CountryMap.kt` and `main/assets/journey/regions.bin` with the obsolete road planner.
- Updated `test/.../journey/RouteTest.kt`, `testDebug/.../JourneyUiTest.kt` and `testDebug/.../WeeklyNotificationTest.kt`.

## Validation

Java 21, Gradle offline, `:app:assembleDebug :app:testDebugUnitTest`. All 82 tests passed, including the existing statistics, tracking detector, circle, leaderboard and dashboard suites. Journey tests cover worldwide search and routing from six inhabited continents and Fiji, absence of location permissions, starting city selection and changes, legacy decoding, persistence, exact carry, date line, polar geometry, long circuits, arrival filtering, camera visibility, horizontal drag, recenter, card dimensions and privacy. The packaged SQLite database passed integrity checking. Query-plan inspection confirmed use of the latitude index.

The original local debug APK was 17,738,153 bytes. The new debug APK was 17,303,359 bytes, a reduction of 434,794 bytes. These are local debug artifacts, not Play download sizes. The geographical assets alone decreased by 158,663 bytes.

The APK uses the separate `in.ashinsabu.flick.debug` application ID. It cannot read a production installation's data. The packaged manifest was inspected with aapt and contains no location permissions.

An independent check of the ranking formula against the packaged data gave these first three stops. They are illustrative test results, computed from the asset.

| Test origin | First | Second | Third |
| --- | --- | --- | --- |
| Kollam | Thiruvananthapuram | Thoothukudi | Colombo |
| London | Luton | Nottingham | Douglas |
| Cape Town | Somerset West | Bredasdorp | Knysna |
| Toronto | Whitby | Belleville | Montréal |
| São Paulo | Mogi das Cruzes | Ubatuba | Rio de Janeiro |
| Sydney | Central Coast | Muswellbrook | Inverell |
| Suva | Navua | Nadi | Port-Vila |

### Physical-device checklist still open

No Android device was attached. Before release, run these checks on supported Android versions, including a low-memory device.

1. Upgrade a build with a saved manual trip and known daily and historical rows. Verify the origin and full total, then reboot, change the origin, cross midnight and cross a week boundary. Confirm no duplicate increments or historical notifications.
2. Try city selection in airplane mode, including duplicate names. Confirm no location prompt appears. Check that users can cancel search, edit their starting city in Settings and reopen the app without losing distance.
3. With tracking active, hide the widget and measure two selected apps. Verify lifetime increases exactly once per accepted distance. Check that pausing stops recording, widget visibility is independent, and weekly and community views still agree.
4. Cross a small town and then a large city on a test installation. Check the private notification, reopening the app, notification denial and channel disablement.
5. Check vertical Home scroll, drag, pinch, marker taps, recenter, interrupted animations and disabled animations. Profile frame times, memory pressure, screen-off and background rendering. Confirm fallback with an unavailable texture.
6. Inspect both card formats with long international names and with privacy enabled and disabled. Send only to an authorized test target and confirm the receiving app opens the previewed image.
