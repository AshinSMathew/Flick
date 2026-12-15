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
        assertEquals(7_000_000L, data.current["com.instagram.android"])
        assertEquals(2_000_000L, data.byApp["com.google.android.youtube"]?.get(today))
        assertEquals(7, data.week.size)
        assertEquals(today.minusDays(6), data.week.first())
        assertEquals(2, data.byApp["com.instagram.android"]?.size)
    }

    @Test fun milestonesUseOnlyRecordedCompletedDaysAndIncludeExactLimit() {
        val data = dashboardData(today, listOf(row(1, 10), row(2, 11), row(3, 0), row(7, 9), row(8, 3)),
            listOf(row(0, 1)), 10)
        assertEquals(1, data.within)
        assertEquals(2, data.recorded)
        assertEquals(22_000_000L, data.weeklyDistance)
    }

    @Test fun sundayStartsFreshAndEndsOnSaturday() {
        val sunday = today.plusDays(1)
        val data = dashboardData(sunday, listOf(row(0, 7)), listOf(row(-1, 2)), 10)
        assertEquals(sunday, data.week.first())
        assertEquals(sunday.plusDays(6), data.week.last())
        assertEquals(mapOf(sunday to 2_000_000L), data.totals)
        assertEquals(0, data.recorded)
    }

    @Test fun weekCrossesNewYearAndExcludesFutureDays() {
        val data = dashboardData(today.minusDays(2), listOf(row(6, 4), row(5, 1), row(0, 8)),
            listOf(row(2, 3)), 10)
        assertEquals(LocalDate.of(2025, 12, 28), data.week.first())
        assertEquals(today, data.week.last())
        assertEquals(8_000_000L, data.weeklyDistance)
        assertEquals(3, data.byApp.getValue("com.instagram.android").size)
    }

    @Test fun selectedPackagesOutsideOriginalListKeepSeparateTotals() {
        val data = dashboardData(today, listOf(row(1, 4, "example.reader")),
            listOf(row(0, 3, "example.reader"), row(0, 2, "example.browser")), 100)
        assertEquals(5_000_000L, data.total)
        assertEquals(7_000_000L, data.byApp.getValue("example.reader").values.sum())
        assertEquals(2_000_000L, data.byApp.getValue("example.browser")[today])
    }

    @Test fun emptyHistoryDoesNotCreateProgress() {
        val data = dashboardData(today, emptyList(), emptyList(), 100)
        assertEquals(0L, data.total)
        assertEquals(0, data.within)
        assertEquals(0, data.recorded)
    }
}
