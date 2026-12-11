package com.scrollmeter.app

import java.text.NumberFormat
import java.util.Locale

fun formatDistance(micrometres: Long, locale: Locale = Locale.getDefault()): String {
    val (divisor, decimals, unit) = when {
        micrometres >= 1_000_000_000L -> Triple(1_000_000_000.0, 2, "km")
        micrometres >= 1_000_000L -> Triple(1_000_000.0, 2, "m")
        else -> Triple(10_000.0, 1, "cm")
    }
    val number = NumberFormat.getNumberInstance(locale).apply {
        minimumFractionDigits = decimals
        maximumFractionDigits = decimals
        isGroupingUsed = false
    }
    return "${number.format(micrometres / divisor)} $unit"
}
