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

    @Test fun weeklyRankingCountsOnlyCompletedDaysAndResetsOnSunday() {
        val sunday = LocalDate.of(2026,12,20)
        val me = Member("1", "Alice", "123456", sunday.minusWeeks(1))
        val people = listOf(me, me.copy(id="2", name="Bob"), me.copy(id="3", name="Cal"))
        val scores = listOf(Score("1", sunday.minusDays(1), 999), Score("1", sunday, 20),
            Score("2", sunday, 15), Score("2", sunday.plusDays(1), 10), Score("1", sunday.plusDays(2), 500))
        assertEquals(listOf(Friend("Bob", false, 25), Friend("Alice", true, 20), Friend("Cal", false, null)),
            weeklyBoard(me, people, scores, sunday.plusDays(2)).members)
        assertEquals(listOf<Long?>(null,null,null), weeklyBoard(me, people, scores, sunday).members.map { it.total })
    }
}
