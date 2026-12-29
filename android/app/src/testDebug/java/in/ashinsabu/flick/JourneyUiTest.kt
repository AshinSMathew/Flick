package `in`.ashinsabu.flick

import android.app.Application
import androidx.compose.foundation.layout.Column
import `in`.ashinsabu.flick.ui.StartingCityPicker
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import `in`.ashinsabu.flick.journey.*
import `in`.ashinsabu.flick.ui.PlaceField
import `in`.ashinsabu.flick.ui.renderJourney
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w320dp-h640dp")
class JourneyUiTest {
    @get:Rule val compose = createComposeRule()
    private fun feature(name: String, code: String, lat: Double, lon: Double) =
        """{"properties":{"name":"$name","type":"city","osm_value":"city","countrycode":"$code"},
            "geometry":{"type":"Point","coordinates":[$lon,$lat]}}"""

    private val index = PlaceIndex { path ->
        val rows = when {
            path.startsWith("/reverse/") -> {
                val lat = path.substringAfter("lat=").substringBefore("&").toDouble()
                val lon = path.substringAfter("lon=").substringBefore("&").toDouble()
                listOf(feature("Near","IN",lat,lon),feature("North","IN",lat+.14,lon),
                    feature("South","IN",lat-.14,lon))
            }
            "Buenos+Aires" in path -> listOf(feature("Buenos Aires","ar",-34.61315,-58.37723))
            "London" in path -> listOf(feature("London","GB",51.5,-.12),feature("London","CA",42.98,-81.2))
            "Tokyo" in path -> listOf(feature("Tokyo","JP",35.68,139.69))
            "Kollam" in path -> listOf(feature("Kollam","IN",8.89,76.59))
            "Kumasi" in path -> listOf(feature("Kumasi","GH",6.69,-1.62))
            "Accra" in path -> listOf(feature("Accra","GH",5.6,-.18))
            else -> emptyList()
        }
        """{"features":[${rows.joinToString()}]}"""
    }

    @Test fun buenosAiresOnboardingRecoversBeforeNetworkAccess() = runBlocking {
        val city = index.search("Buenos Aires, Argentina").first()
        assertEquals("AR", city.countryCode)
        val original = Route(city, 42)
        val recovered = Journal.restore(original.encode(), city)
        val raw = recovered.encode()
        assertEquals(Journal(original, emptyList()).encode(), raw)
        val restarted = Journal.restore(raw, city)
        assertEquals(city, restarted.route.origin)
        assertEquals(42L, restarted.route.seed)
        assertTrue(restarted.route.candidates(index).isNotEmpty())
        assertEquals(raw, restarted.encode())
        assertTrue(runCatching { Journal.restore(original.encode()+"\n#log broken", city) }.isFailure)
        if (System.getenv("FLICK_TEST_LIVE") == "1") {
            val path = restarted.route
            val leg = requireNotNull(LocalRouter(RoadTiles()::load).fetch(path, path.candidates(index).first()))
            val extended = restarted.append(leg, index, 0L)
            assertTrue(extended.route.length > 0L)
            assertEquals(extended.route.points, Journal.restore(extended.encode(), city).route.points)
            println("Buenos Aires road vertices: ${extended.route.points.size}")
        }
    }

    @Test fun worldSearch() = runBlocking {
        assertEquals(listOf("GB","CA"),index.search("London").map { it.countryCode })
        assertEquals(Point(-34.61315,-58.37723), index.search("Buenos Aires, Argentina").first().at)
        assertTrue(index.search("   ").isEmpty())
        assertTrue(index.search("q").isEmpty())
        assertTrue(index.search("zzzznnnyyzqq").isEmpty())
        val invalid = listOf(feature("Bad","IN",91.0,0.0),feature("Missing","",1.0,1.0),
            feature("Address","GB",1.0,1.0).replace("city","house"))
        assertTrue(photonPlaces("""{"features":[${invalid.joinToString()}]}""").isEmpty())
        val offline = PlaceIndex { throw java.io.IOException() }
        assertTrue(runCatching { offline.search("London") }.exceptionOrNull() is java.io.IOException)
    }

    private fun choose(label: String, city: String) {
        compose.onNodeWithTag("journey-"+label).performTextInput(city)
        val result = hasText(city) and hasClickAction() and !hasSetTextAction()
        compose.waitUntil(10000) { compose.onAllNodes(result).fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodes(result).onFirst().performClick()
    }

    @Test fun onlyStartingCityIsRequested() {
        var saved: City? = null
        compose.setContent {
            MaterialTheme {
                Column {
                    var city by remember { mutableStateOf<City?>(null) }
                    StartingCityPicker(index,city) { saved=it; city=it; true }
                }
            }
        }
        val label = "Your location"
        compose.onNodeWithText("Find nearby city").assertDoesNotExist()
        compose.onNodeWithText(label).performClick()
        compose.onNodeWithText("Search online for a city", substring = true).assertDoesNotExist()
        choose(label,"Kumasi")
        compose.runOnIdle { assertEquals("Kumasi",saved?.name) }
        compose.onNodeWithTag("journey-"+label).assertTextContains("Kumasi",substring=true)
        compose.onNodeWithText("destination",substring=true).assertDoesNotExist()
        compose.onNodeWithText(label).performClick()
        choose(label,"Accra")
        compose.runOnIdle { assertEquals("Accra",saved?.name) }
    }

    @Test fun startingCitySelection() {
        compose.setContent {
            MaterialTheme {
                var active by remember { mutableStateOf("") }
                Column {
                    for (label in listOf("Starting city")) {
                        var city by remember { mutableStateOf<City?>(null) }
                        PlaceField(label,city,index,active==label,true,{ active=label },{ active="" }) {
                            city=it
                        }
                    }
                }
            }
        }
        for ((label,query) in listOf("Starting city" to "Kumasi")) {
            val field = compose.onNodeWithTag("journey-"+label)
            field.performClick()
            compose.onNodeWithText("India").assertDoesNotExist()
            field.performTextInput("abc")
            compose.onNodeWithText("Clear").performClick()
            field.performTextInput(query)
            compose.waitUntil(10000) { compose.onAllNodes(hasText(query) and hasClickAction() and
                !hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
            compose.onAllNodes(hasText(query) and !hasSetTextAction()).onFirst().performClick()
            field.assert(!hasSetTextAction()).assertTextContains(query, substring = true)
            compose.onNodeWithText("Clear").assertDoesNotExist()
        }
    }

    @Test fun worldRoutesArePersistentAndIndependentOfBatching() = runBlocking {
        for (name in listOf("Kollam, India","London, UK","Tokyo","Buenos Aires, Argentina")) {
            val start=index.search(name).first()
            assertTrue(index.nearby(start.at, 5.0).any { it.at.distance(start.at) < KM })
            val base=Route(start,42)
            val first=base.candidates(index)
            assertTrue(first.isNotEmpty())
            assertEquals(first,Route.decode(base.encode())!!.candidates(index))
            assertFalse(start in first)
            assertTrue(first.all { it.countryCode.isNotBlank() })
        }
        assertTrue(PlaceIndex { """{"features":[]}""" }.nearby(Point(0.0,-140.0),35.0).isEmpty())
    }

    @Test fun noPermissionStillWorksOffline() = runBlocking {
        val context=ApplicationProvider.getApplicationContext<Application>()
        @Suppress("DEPRECATION")
        val permissions = context.packageManager.getPackageInfo(context.packageName,
            android.content.pm.PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty()
        assertFalse(permissions.any { it.endsWith("_LOCATION") })
        val start=index.search("Tokyo, Japan").first()
        assertTrue(Route(start,1).points.isEmpty())
        assertNull(decodeRoad(org.json.JSONObject("""{"code":"NoRoute"}"""), Route(start,1),start))
    }

    private val berlin = City("Berlin","Germany","","Europe",Point(52.517037,13.388860),3000000)
    private val target = berlin.copy(at=Point(52.529407,13.397634))
    private fun response(name: String = "road") = org.json.JSONObject(requireNotNull(javaClass.getResourceAsStream("/berlin-$name.json"))
        .bufferedReader().use { it.readText() })

    // Recorded OSRM Berlin example, © OpenStreetMap contributors, ODbL.
    @Test fun fullRoadGeometryAndOfflineRestore() {
        val start = Route(berlin,77)
        val leg = requireNotNull(decodeRoad(response(),start,target))
        val log = Journal(start,emptyList()).append(leg,index,Long.MAX_VALUE)
        val trip = log.route
        assertTrue(trip.points.size > 120)
        assertNotEquals(berlin.at,trip.points.first())
        assertEquals(1888.0, trip.length/1e6,0.5)
        assertTrue(trip.length > berlin.at.distance(target.at))
        assertEquals("Friedrichstraße",trip.road(trip.progress(0)))
        assertEquals("Torstraße",trip.road(trip.progress(trip.length)))
        assertTrue(trip.heading(0) > 300)
        assertTrue(trip.heading(trip.length) in 30.0..150.0)
        val cached = Journal.restore(log.encode(),berlin)
        assertEquals(trip.points,cached.route.points)
        assertEquals(trip.progress(KM),cached.route.progress(KM))
        assertEquals(trip.points.last(),cached.route.progress(9*KM).position)
        assertTrue(cached.entries.all { it.status == "historical" })
        assertNull(decodeRoad(response(),trip,target))
        assertTrue(runCatching { Route(berlin,77,listOf(leg,leg)) }.isFailure)
        val ferry = response()
        ferry.getJSONArray("routes").getJSONObject(0).getJSONArray("legs").getJSONObject(0)
            .getJSONArray("steps").getJSONObject(0).put("mode","ferry")
        assertNull(decodeRoad(ferry,start,target))
    }

    @Test fun roundedSnapOnNextRoadAndCarryOver() {
        val base = Route(berlin,77)
        val first = requireNotNull(decodeRoad(response(),base,target))
        val trip = Route(berlin,77,listOf(first))
        val next = berlin.copy(at=Point(52.5260,13.4169))
        val extension = requireNotNull(decodeRoad(response("extension"),trip,next))
        assertEquals(trip.end,extension.points.first())
        val continued = Journal(trip,emptyList()).append(extension,index,0).route
        assertEquals(trip.end,continued.progress(trip.length).position)
        assertEquals(3336.5,continued.length/1e6,0.5)
        val second = Route(target,77,listOf(extension))
        assertEquals(second.progress(KM),continued.progress(trip.length+KM).let {
            it.copy(index=it.index-trip.points.lastIndex)
        })
        val separated = response("extension")
        separated.getJSONArray("routes").getJSONObject(0).getJSONArray("legs").getJSONObject(0)
            .getJSONArray("steps").getJSONObject(0).getJSONObject("geometry").getJSONArray("coordinates")
            .getJSONArray(0).put(1,52.529420)
        assertNull(decodeRoad(separated,trip,next))
    }

    @Test fun seededNearbyStopsAndSilentMigration() = runBlocking {
        val start=index.search("Kollam, India").first()
        val results=(1L..12L).map { Route(start,it).candidates(index).first() }
        assertTrue(results.distinct().size>1)
        val event = Discovery(results.first(),KM,true,10,"posted")
        val old="#earth1\n"+start.encode()+"\n"+results.first().encode()+"\n#seed 11\n#log today|1|10\n"+event.encode()
        val migrated=Journal.restore(old,start)
        assertEquals(start,migrated.route.origin)
        assertEquals(11L,migrated.route.seed)
        assertEquals(listOf(event),migrated.legacy)
        assertEquals(1,migrated.limits.count)
        assertTrue(migrated.route.points.isEmpty())
        assertEquals(migrated.encode(),Journal.restore(migrated.encode(),start).encode())
        assertTrue(migrated.reserve(10*KM,1,"today",true,3).second.isEmpty())
    }

    @Test fun notificationIconRemainsAvailable() {
        val drawable=ApplicationProvider.getApplicationContext<Application>().getDrawable(R.drawable.ic_notification_flick)
        assertNotNull(drawable)
    }

    @Test fun renderOnlyWhileVisibleAndResumed() {
        assertTrue(renderJourney(true,true,false))
        assertFalse(renderJourney(false,true,false))
        assertFalse(renderJourney(true,false,false))
        assertFalse(renderJourney(true,true,true))
    }
}
