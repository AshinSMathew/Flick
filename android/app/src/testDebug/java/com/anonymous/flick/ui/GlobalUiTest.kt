package `in`.ashinsabu.flick.ui

import android.app.Application
import androidx.compose.material3.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import `in`.ashinsabu.flick.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w320dp-h640dp")
class GlobalUiTest {
    @get:Rule val compose = createComposeRule()
    private val week = LocalDate.of(2026, 12, 20)
    private val leaders = (1L..25L).map {
        PublicRank(it, "Player$it", "IN", 30_000_000_000L-it)
    }
    private val page = GlobalPage(week, 0, 500, false, false, 128, leaders.take(3), leaders,
        PublicRank(128, "Outside", "GB", 3_420_000_000))

    @Test fun personalRankStaysVisibleOnSmallScreen() {
        compose.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                GlobalContent(week, week, page, false, null, false, false, {}, {}, {}, {}, {})
            }
        }
        compose.onNodeWithText("#128").assertIsDisplayed()
        compose.onNodeWithText("3.42 km").assertIsDisplayed()
        compose.onNodeWithText("Player25").assertDoesNotExist()
        compose.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Player25"))
        compose.onNodeWithText("#128").assertIsDisplayed()
        compose.onNodeWithText("Next").performScrollTo().assertIsEnabled()
    }

    @Test fun noPlaceholderAndPreviousResults() {
        var pressed = false
        compose.setContent {
            MaterialTheme(colorScheme = lightColorScheme()) {
                GlobalContent(week, week, page.copy(mine=null), false, null, false, false,
                    {}, {}, { pressed = true }, {}, {})
            }
        }
        compose.onNodeWithText("Your ranking will appear after your first daily update.").assertIsDisplayed()
        compose.onNodeWithText("Last week’s results").performClick()
        assertTrue(pressed)
    }

    @Test fun hallShowsFinalWinnerAndCountry() {
        compose.setContent {
            MaterialTheme {
                val show = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
                GlobalContent(week, week, page, false, null, false, false, {}, {}, {}, {}, { show.value = true })
                if (show.value) HallOfFame({ listOf(WeeklyWinner(week.minusWeeks(1), "Alex", "IN")) }) {
                    show.value = false
                }
            }
        }
        compose.onNodeWithText("Week 2").assertIsDisplayed()
        compose.onNodeWithText("Hall of Fame").performClick()
        compose.onNodeWithText("Week 1").assertIsDisplayed()
        compose.onNodeWithText("Alex").assertIsDisplayed()
        compose.onNodeWithText("India", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Close").performClick()
        compose.onNodeWithText("Alex").assertDoesNotExist()
    }

    @Test fun disclosureRequiresAnExplicitChoice() {
        var consent: Boolean? = null
        compose.setContent { MaterialTheme { TrackingDisclosure({ consent = true }, { consent = false }) } }
        assertNull(consent)
        compose.onNodeWithText("Not Now").performClick()
        assertEquals(false, consent)
        compose.onNodeWithText("Agree and Continue").performClick()
        assertEquals(true, consent)
    }

    @Test fun chooseAndChangeCountry() {
        compose.setContent {
            val code = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("") }
            MaterialTheme { CountryDropdown(code.value) { code.value = it } }
        }
        compose.onNodeWithText("Country (optional)").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("IN")
        compose.onNodeWithText("India").performClick()
        compose.onNodeWithText("India", substring = true).performClick()
        compose.onNode(hasSetTextAction()).performTextInput("United King")
        compose.onNodeWithText("United Kingdom").performClick()
        compose.onNodeWithText("United Kingdom", substring = true).assertIsDisplayed()
    }

    @Test fun leavingRequiresConfirmation() {
        var left = false
        compose.setContent {
            MaterialTheme {
                val confirm = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
                GlobalContent(week, week, page, false, null, false, false, {}, { confirm.value = true }, {}, {}, {})
                if (confirm.value) LeaveConfirmation({ confirm.value = false }) { left = true }
            }
        }
        compose.onNodeWithText("Leave").performClick()
        compose.onNodeWithText("Cancel").performClick()
        assertFalse(left)
        compose.onNodeWithText("Leave").performClick()
        compose.onNode(hasText("Leave") and hasAnyAncestor(isDialog())).performClick()
        assertTrue(left)
    }
}
