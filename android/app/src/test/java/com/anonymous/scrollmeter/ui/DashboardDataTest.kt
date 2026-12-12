package com.anonymous.scrollmeter.ui

import com.anonymous.scrollmeter.data.DailyScrollStats
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class DashboardDataTest {
    private val today = LocalDate.of(2026, 1, 3)
    private fun row(days: Long, metres: Long, id: String = "com.instagram.android") =
        DailyScrollStats(today.minusDays(days).toString(), id, metres * 1_000_000L, metres * 1_000_000L, 0, 0)

    @Test fun liveRowsReplaceTodaysSavedRecord() {
        val data = dashboardData(today, listOf(row(0, 6), row(6, 5), row(7, 1)),
            listOf(row(0, 7), row(0, 2, "com.google.android.youtube")), 10)
        assertEquals(9_000_000L, data.total)
        assertEquals(7_000_000L, data.current["Instagram"])
        assertEquals(2_000_000L, data.byApp["YouTube"]?.get(today))
        assertEquals(7, data.week.size)
        assertEquals(today.minusDays(6), data.week.first())
        assertEquals(2, data.byApp["Instagram"]?.size)
    }

    @Test fun milestonesUseOnlyRecordedCompletedDaysAndIncludeExactLimit() {
        val data = dashboardData(today, listOf(row(1, 10), row(2, 11), row(3, 0), row(7, 9), row(8, 3)),
            listOf(row(0, 1)), 10)
        assertEquals(3, data.within)
        assertEquals(2, data.recentWithin)
        assertEquals(3, data.recorded)
    }

    @Test fun emptyHistoryDoesNotCreateProgress() {
        val data = dashboardData(today, emptyList(), emptyList(), 100)
        assertEquals(0L, data.total)
        assertEquals(0, data.within)
        assertEquals(0, data.recorded)
    }
}
