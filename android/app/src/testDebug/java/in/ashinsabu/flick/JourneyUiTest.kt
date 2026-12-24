package `in`.ashinsabu.flick

import android.app.Application
import androidx.compose.foundation.layout.Column
import `in`.ashinsabu.flick.ui.StartingCityPicker
import `in`.ashinsabu.flick.ui.JourneyMap
import `in`.ashinsabu.flick.ui.Card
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
    private val index by lazy { PlaceIndex(ApplicationProvider.getApplicationContext<Application>()) }
    @After fun close() = index.close()

    @Test fun worldSearch() = runBlocking {
        for ((query, name) in listOf(
            "New Delhi, India" to "New Delhi", "Kollam, India" to "Kollam", "Dubai, UAE" to "Dubai",
            "London, United Kingdom" to "London", "New York, USA" to "New York City",
            "Tokyo, Japan" to "Tokyo", "Sydney, Australia" to "Sydney", "Toronto, Canada" to "Toronto",
            "Cape Town, South Africa" to "Cape Town", "Sao Paulo, Brazil" to "São Paulo",
            "Reykjavik, Iceland" to "Reykjavík", "Singapore" to "Singapore",
            "Seoul, South Korea" to "Seoul", "Auckland, New Zealand" to "Auckland",
            "BANGALORE" to "Bengaluru", "Bengaluru" to "Bengaluru", "Londno" to "London",
            "Kumasi, Ghana" to "Kumasi", "Dunedin, Otago" to "Dunedin", "東京" to "Tokyo"
        )) {
            val cities = index.search(query)
            assertTrue(query + ": " + cities.map { it.name },cities.any { it.name == name })
            assertTrue(cities.size <= 7)
        }
        assertEquals("London",index.search("UK").first().name)
        assertEquals("New Delhi",index.search("India").first().name)
        assertEquals("Canada",index.search("London, Canada").first().country)
        val london = index.search("Lon")
        assertTrue(london.any { it.name == "London" && it.region=="Ontario" })
        assertTrue(london.any { it.name == "London" && it.country=="United Kingdom" })
        assertTrue(index.search("   ").isEmpty())
        assertTrue(index.search("q").isEmpty())
        assertTrue(index.search("zzzznnnyyzqq").isEmpty())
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
        val label = "Select your starting city"
        compose.onNodeWithText("Find nearby city").assertDoesNotExist()
        compose.onNodeWithText(label).performClick()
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
        for (name in listOf("Kollam, India","London, UK","Cape Town","Toronto","Sao Paulo, Brazil","Sydney, Australia","Suva, Fiji")) {
            val start=index.search(name).first()
            assertTrue(index.nearby(start.at, 5.0).any { it.at == start.at })
            val base=Route(listOf(start))
            val first=base.extend(0,index)
            val route=base.extend(15000*KM,index)
            val resumed=Route.decode(first.encode())!!.extend(15000*KM,index)
            assertEquals(route.encode(),resumed.encode())
            assertEquals(route.stops.size,route.stops.distinctBy { it.at }.size)
            assertTrue(route.stops.map { it.country }.distinct().size>1)
            assertTrue(route.stops.all { it.continent.isNotBlank() })
            assertTrue(route.length>15000*KM)
        }
        assertTrue(index.nearby(Point(0.0,-140.0), 35.0).isEmpty())
    }

    @Test fun noPermissionStillWorksOffline() = runBlocking {
        val context=ApplicationProvider.getApplicationContext<Application>()
        @Suppress("DEPRECATION")
        val permissions = context.packageManager.getPackageInfo(context.packageName,
            android.content.pm.PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty()
        assertFalse(permissions.any { it.endsWith("_LOCATION") })
        val start=index.search("Tokyo, Japan").first()
        val trip=Route(listOf(start)).extend(Long.MAX_VALUE,index)
        assertTrue(trip.closed)
        assertTrue(trip.progress(Long.MAX_VALUE).laps>0)
        assertTrue(trip.stops.size<=129)
    }

    @Test fun globeAndPrivateCard() {
        val trip=runBlocking { Route(listOf(index.search("London, UK").first())).extend(KM,index) }
        compose.setContent { MaterialTheme { JourneyMap(trip,KM) } }
        compose.waitUntil(15000) {
            compose.onAllNodes(hasContentDescription("Virtual Earth",substring=true)).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNode(hasContentDescription("Virtual Earth",substring=true)).performTouchInput { swipeLeft() }
        compose.onNodeWithText("Recenter").performClick()
        val public=Card(trip,KM,"comparison")
        assertNull(public.privateCopy().route)
        runBlocking {
            val context=ApplicationProvider.getApplicationContext<Application>()
            assertEquals(1920,public.draw(context,false).height)
            assertEquals(1080,public.privateCopy().draw(context,true).height)
        }
    }

    @Test fun renderOnlyWhileVisibleAndResumed() {
        assertTrue(renderJourney(true,true,false))
        assertFalse(renderJourney(false,true,false))
        assertFalse(renderJourney(true,false,false))
        assertFalse(renderJourney(true,true,true))
    }
}
