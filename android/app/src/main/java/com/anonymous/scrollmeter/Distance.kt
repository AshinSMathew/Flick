package com.anonymous.scrollmeter

import java.time.LocalDate
import java.time.Instant
import java.time.ZoneId

fun LocalDate.weekStart(): LocalDate = minusDays((dayOfWeek.value % 7).toLong())

fun formatDistance(um: Long): String = when {
    um < 1_000_000 -> "%.1f cm".format(um / 10_000.0)
    um < 1_000_000_000 -> "%.2f m".format(um / 1_000_000.0)
    else -> "%.2f km".format(um / 1_000_000_000.0)
}

fun localDay(timestamp: Long, zone: ZoneId = ZoneId.systemDefault()): LocalDate =
    Instant.ofEpochMilli(timestamp).atZone(zone).toLocalDate()
