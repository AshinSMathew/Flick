package `in`.ashinsabu.flick

import android.app.Application
import androidx.compose.foundation.layout.Column
import `in`.ashinsabu.flick.ui.JourneyMap
import `in`.ashinsabu.flick.ui.Atlas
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

    @Test fun bothFieldsSelectAndKeepChoices() {
        compose.setContent {
            MaterialTheme {
                var active by remember { mutableStateOf("") }
                Column {
                    for (label in listOf("From","To")) {
                        var city by remember { mutableStateOf<City?>(null) }
                        PlaceField(label,city,index,active==label,true,{ active=label },{ active="" }) {
                            city=it
                        }
                    }
                }
            }
        }
        for ((label,query) in listOf("From" to "Kumasi","To" to "Valdivia")) {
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
        compose.onNodeWithTag("journey-From").assertTextContains("Kumasi",substring=true)
        compose.onNodeWithTag("journey-To").assertTextContains("Valdivia",substring=true)
    }

    @Test fun mapReflectsEndpointChangesAndReframes() {
        val places = runBlocking { listOf("London, UK","Paris, France","Berlin, Germany").map {
            index.search(it).first()
        } }
        val route = mutableStateOf(Route.plan(places[0], places[1], emptyList()))
        compose.setContent {
            MaterialTheme {
                val trip = route.value
                key(trip) {
                    JourneyMap(Atlas(emptyList(), places, trip),trip.progress(trip.length/2),"Halfway")
                }
            }
        }
        compose.onNodeWithContentDescription("Virtual route from London to Paris. Now Halfway").assertIsDisplayed()
        compose.onNodeWithText("Zoom to me").performClick()
        compose.onNodeWithText("Full route").assertIsDisplayed()
        compose.runOnIdle { route.value = Route.plan(places[1],places[2],emptyList()) }
        compose.onNodeWithContentDescription("Virtual route from Paris to Berlin. Now Halfway").assertIsDisplayed()
        compose.onNodeWithText("Zoom to me").assertIsDisplayed()
    }

    @Test fun renderOnlyWhileVisibleAndResumed() {
        assertTrue(renderJourney(true,true,false))
        assertFalse(renderJourney(false,true,false))
        assertFalse(renderJourney(true,false,false))
        assertFalse(renderJourney(true,true,true))
    }
}
