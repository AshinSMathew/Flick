package com.anonymous.scrollmeter

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class CircleTest {
    @Test fun excludesTodayAndDatesBeforeJoining() {
        val day = LocalDate.of(2026,12,19)
        assertEquals(emptyList<LocalDate>(), pendingDays(day, day))
        assertEquals(listOf(day), pendingDays(day, day.plusDays(1)))
        assertEquals(listOf(day, day.plusDays(1)), pendingDays(day, day.plusDays(2)))
        assertEquals(emptyList<LocalDate>(), pendingDays(day, day.minusDays(1)))
    }

    @Test fun offlineRetryIsBoundedAndIncludesYesterdayAcrossYearBoundary() {
        val today = LocalDate.of(2027,1,1)
        val days = pendingDays(today.minusMonths(1), today)
        assertEquals(7, days.size)
        assertEquals(today.minusDays(7), days.first())
        assertEquals(today.minusDays(1), days.last())
    }
}
