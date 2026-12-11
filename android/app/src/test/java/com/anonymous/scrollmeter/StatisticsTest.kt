package com.anonymous.scrollmeter

import com.anonymous.scrollmeter.data.DailyScrollStats
import com.anonymous.scrollmeter.data.add
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class StatisticsTest {
    @Test fun localCalendarDayRollsOverAtLocalMidnight() {
        val zone = ZoneId.of("Asia/Kolkata")
        val edge = Instant.parse("2026-12-11T18:30:00Z").toEpochMilli()
        assertEquals(LocalDate.of(2026, 12, 11), localDay(edge - 1, zone))
        assertEquals(LocalDate.of(2026, 12, 12), localDay(edge, zone))
        assertEquals(LocalDate.of(2026, 12, 11), localDay(edge, ZoneId.of("UTC")))
    }

    @Test fun aggregatesBothMeasurementMethodsForOneAppDay() {
        val pixels = DailyScrollStats("2026-12-11", "com.instagram.android", 32_000, 32_000, 0, 100)
        val page = pixels.copy(total = 148_000, pixelDistance = 0, viewportDistance = 148_000, updatedAt = 200)
        assertEquals(pixels.copy(total = 180_000, viewportDistance = 148_000, updatedAt = 200), pixels.add(page))
    }

    @Test fun formatsUnitsAtRequestedThresholds() {
        val original = Locale.getDefault()
        try {
            Locale.setDefault(Locale.US)
            assertEquals("0.0 cm", formatDistance(0))
            assertEquals("12.5 cm", formatDistance(125_000))
            assertEquals("1.00 m", formatDistance(1_000_000))
            assertEquals("999.50 m", formatDistance(999_500_000))
            assertEquals("1.25 km", formatDistance(1_250_000_000))
        } finally {
            Locale.setDefault(original)
        }
    }
}
