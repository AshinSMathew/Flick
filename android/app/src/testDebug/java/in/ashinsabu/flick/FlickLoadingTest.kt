package `in`.ashinsabu.flick.ui

import android.app.Application
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import `in`.ashinsabu.flick.GlobalPage
import `in`.ashinsabu.flick.PublicRank
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w320dp-h640dp")
class FlickLoadingTest {
    @get:Rule val compose = createComposeRule()

    private fun assertCentered() {
        val area = compose.onNodeWithTag("area").fetchSemanticsNode().boundsInRoot
        val loader = compose.onNodeWithContentDescription("Loading").assertIsDisplayed()
            .assertWidthIsEqualTo(100.dp).assertHeightIsEqualTo(100.dp).fetchSemanticsNode().boundsInRoot
        assertEquals(area.center.x, loader.center.x, 1f)
        assertEquals(area.center.y, loader.center.y, 1f)
    }

    @Test fun startupCentersWithinInsetsAndRevealsReadyContent() {
        val ready = mutableStateOf(false)
        val navigation = mutableStateOf(false)
        compose.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Scaffold(bottomBar = {
                    if (navigation.value) NavigationBar { Text("History") }
                }) { padding ->
                    Box(Modifier.fillMaxSize().padding(padding).padding(top = 24.dp).testTag("area")) {
                        StartupContent(!ready.value, false, {}) { Text("Ready") }
                    }
                }
            }
        }
        assertCentered()
        compose.runOnIdle { navigation.value = true }
        compose.onNodeWithText("History").assertIsDisplayed()
        assertCentered()
        compose.runOnIdle { ready.value = true }
        compose.onNodeWithText("Ready").assertIsDisplayed()
        compose.onNodeWithContentDescription("Loading").assertDoesNotExist()
    }

    @Test fun startupFailureCanRetryAndRecover() {
        val failed = mutableStateOf(true)
        compose.setContent {
            StartupContent(failed.value, failed.value, { failed.value = false }) { Text("Home") }
        }
        compose.onNodeWithContentDescription("Loading").assertDoesNotExist()
        compose.onNodeWithText("Retry").performClick()
        compose.onNodeWithText("Home").assertIsDisplayed()
    }

    @Test fun inlineLoaderCentersInRankingPanel() {
        compose.setContent {
            MaterialTheme(colorScheme = lightColorScheme()) {
                Column(Modifier.padding(18.dp)) {
                    Text("Friend Circle")
                    Box(Modifier.fillMaxWidth().height(152.dp).testTag("area")) {
                        LoadingContent(true) { Text("Results") }
                    }
                }
            }
        }
        assertCentered()
        compose.onNodeWithText("Friend Circle").assertIsDisplayed()
    }

    @Test fun globalCentersThenRetainsResultsDuringRefresh() {
        val week = LocalDate.of(2026, 12, 20)
        val page = mutableStateOf<GlobalPage?>(null)
        val loading = mutableStateOf(true)
        val error = mutableStateOf<String?>(null)
        var retried = false
        compose.setContent {
            MaterialTheme(colorScheme = lightColorScheme()) {
                Box(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 36.dp).testTag("area")) {
                    GlobalContent(week, week, page.value, loading.value, error.value,
                        false, false, { retried = true }, {}, {}, {}, {})
                }
            }
        }
        assertCentered()
        compose.runOnIdle {
            error.value = "Offline"
            loading.value = false
        }
        compose.onNodeWithText("Retry").performClick()
        assertTrue(retried)
        compose.runOnIdle {
            val row = PublicRank(1, "Alex", "CA", 1500000)
            page.value = GlobalPage(week, 0, 0, false, false, 1, emptyList(), listOf(row), row)
            error.value = null
            loading.value = true
        }
        compose.onNodeWithText("#1").assertIsDisplayed()
        compose.onNodeWithText("Alex").assertIsDisplayed()
        compose.runOnIdle { loading.value = false }
        compose.onNodeWithContentDescription("Loading").assertDoesNotExist()
    }
}
