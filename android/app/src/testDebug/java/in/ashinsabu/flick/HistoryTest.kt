package `in`.ashinsabu.flick

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import `in`.ashinsabu.flick.data.*
import `in`.ashinsabu.flick.ui.History
import `in`.ashinsabu.flick.ui.dashboardData
import kotlinx.coroutines.*
import java.time.LocalDate
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w320dp-h640dp")
class HistoryTest {
    @get:Rule val compose = createComposeRule()

    @Test fun threeWeeksAcrossNewYear() {
        val today = LocalDate.of(2026,12,27)
        fun row(days: Long, id: String, m: Long) =
            DailyScrollStats(today.minusDays(days).toString(),id,m*1000000L,0,0,0)
        val rows = listOf(row(6,"a",4),row(6,"b",6),row(5,"a",5),row(1,"c",1),row(-1,"future",8))
        val observed = (0L..7L).associate { today.minusDays(it) to 0L }
        val current = dashboardData(today,rows,emptyList(),0,0,observed)
        assertEquals(mapOf(today to 0L),current.totals)
        val previous = dashboardData(today,rows,emptyList(),0,1,observed)
        assertEquals(16000000L,previous.weeklyDistance)
        assertEquals(9000000L,previous.byApp.getValue("a").values.sum())
        assertEquals(7,previous.totals.size)
        compose.setContent {
            MaterialTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    History(today,rows,emptyList(),observed,16000000)
                }
            }
        }
        val next = compose.onNodeWithContentDescription("Next week")
        val prev = compose.onNodeWithContentDescription("Previous week")
        next.assertIsNotEnabled()
        compose.onNodeWithText("27 Dec – 2 Jan").assertExists()
        prev.performClick()
        compose.onNodeWithText("20 Dec – 26 Dec").assertExists()
        compose.onNode(hasText("Monday, 21 Dec") and hasClickAction()).performScrollTo().performClick()
        compose.onNodeWithText("60.0%").assertExists()
        compose.onNodeWithText("40.0%").assertExists()
        prev.performScrollTo().performClick()
        prev.assertIsNotEnabled()
        compose.onNodeWithText("13 Dec – 19 Dec").assertExists()
        compose.onNodeWithText("No history recorded for this week.").assertExists()
        next.performClick()
        next.performClick()
        next.assertIsNotEnabled()
        compose.onNodeWithText("27 Dec – 2 Jan").assertExists()
    }

    @Test fun legacyTotalsAndLateWritesStayDisjoint() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Application>(),
            FlickDatabase::class.java).build()
        val scope = CoroutineScope(Dispatchers.Unconfined + SupervisorJob())
        try {
            val today = LocalDate.now()
            val oldest = today.weekStart().minusWeeks(2)
            val legacy = today.weekStart().minusDays(1)
            db.stats().savePrevious(PreviousDistance(total=500))
            db.stats().archive(ClosedDay(legacy.toString(),500))
            val stats = ScrollStatsRepository(db,scope)
            stats.flush()
            stats.record(oldest.minusDays(1).toString(),"expired",20,false,0)
            stats.record(oldest.toString(),"kept",30,false,0)
            stats.record(legacy.toString(),"late",40,true,0)
            stats.record(today.plusDays(1).toString(),"timezone",50,true,0)
            stats.flush()
            val restart = ScrollStatsRepository(db,scope)
            restart.flush()
            assertEquals(640L,restart.lifetime.value)
            assertEquals(520L,db.stats().previous())
            assertEquals(540L,restart.completedTotal(legacy))
            assertEquals(500L,restart.dayBaselines.value[legacy])
            assertEquals(setOf("kept","late","timezone"),restart.rows.value.map { it.packageId }.toSet())
            assertEquals(0L,restart.dayBaselines.value[today])
            assertFalse(restart.dayBaselines.value.containsKey(oldest.plusDays(1)))
        } finally {
            scope.cancel()
            db.close()
        }
    }
}
