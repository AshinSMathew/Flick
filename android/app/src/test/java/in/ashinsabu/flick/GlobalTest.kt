package `in`.ashinsabu.flick

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class GlobalTest {
    @Test fun isoTerritoriesAndFlags() {
        assertEquals(249, countries.distinctBy { it.code }.size)
        assertEquals(countries.sortedBy { it.name }, countries)
        assertEquals("🇮🇳", country("IN")!!.flag)
        assertEquals("United Kingdom", country("GB")!!.name)
    }

    @Test fun searchCountries() {
        assertEquals("IN", countriesMatching(" in ").first().code)
        assertEquals("GB", countriesMatching("united king").single().code)
        assertTrue(countriesMatching("unknown country").isEmpty())
    }

    @Test fun weeksContinueAcrossYears() {
        assertEquals(1L, weekNumber(LocalDate.parse("2026-12-19")))
        assertEquals(2L, weekNumber(LocalDate.parse("2026-12-20")))
        assertEquals(4L, weekNumber(LocalDate.parse("2027-01-03")))
    }

    @Test fun lateSaturdayAndDateLine() {
        val start = LocalDate.parse("2026-12-13")
        assertEquals(Instant.parse("2026-12-22T00:00:00Z"), start.cutoff())
        for (zone in listOf("Pacific/Kiritimati","Etc/GMT+12","Asia/Kolkata","America/Los_Angeles")) {
            val midnight = start.plusWeeks(1).atStartOfDay(ZoneId.of(zone)).toInstant()
            assertTrue(midnight.isBefore(start.cutoff()))
            assertEquals(start, midnight.minusMillis(1).atZone(ZoneId.of(zone)).toLocalDate().weekStart())
            assertEquals(start.plusWeeks(1), midnight.atZone(ZoneId.of(zone)).toLocalDate().weekStart())
        }
        assertEquals(start, pendingDays(start, start.plusDays(9),10).first())
        assertFalse(start.plusDays(9) in pendingDays(start,start.plusDays(9),10))
    }

    @Test fun notificationRoutesOnlyToPastSundays() {
        val week = utcWeek().minusWeeks(1)
        assertEquals(week, resultWeek(week.toString()))
        assertNull(resultWeek(week.plusDays(1).toString()))
        assertNull(resultWeek(utcWeek().toString()))
        assertNull(resultWeek("broken"))
    }
}
