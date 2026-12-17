package com.anonymous.scrollmeter.data

import com.anonymous.scrollmeter.tracking.INSTAGRAM
import com.anonymous.scrollmeter.tracking.FACEBOOK
import com.anonymous.scrollmeter.tracking.FACEBOOK_LITE
import com.anonymous.scrollmeter.tracking.YOUTUBE
import com.anonymous.scrollmeter.tracking.appName
import java.time.LocalDate

const val MICROMETRES_PER_METRE = 1_000_000L
val limitRange = 1..10_000

data class LimitScope(val packageId: String?) {
    companion object {
        val Overall = LimitScope(null)
        val Instagram = LimitScope(INSTAGRAM)
        val YouTube = LimitScope(YOUTUBE)
        val Facebook = LimitScope(FACEBOOK)
        val FacebookLite = LimitScope(FACEBOOK_LITE)
        val legacy = listOf(Overall, Instagram, YouTube, Facebook, FacebookLite)
    }

    val receiptId get() = legacy.indexOf(this).takeIf { it >= 0 }?.let { (701 + it).toString() } ?: packageId!!
    val label get() = packageId?.let(::appName) ?: "Overall"

    fun metres(settings: Settings): Int? =
        if (this == Overall) settings.dailyLimitMetres else settings.appLimits[this]

    fun distance(rows: List<DailyScrollStats>): Long =
        rows.sumOf { if (packageId == null || it.packageId == packageId) it.total else 0L }
}

data class LimitAlert(val scope: LimitScope, val metres: Int, val day: LocalDate) {
    val receipt get() = "$day/${scope.receiptId}/$metres"
}

// Keep separate receipts for each configured threshold. Raising a limit allows
// a new alert, while switching back to a threshold already reported stays quiet.
internal fun LimitAlert.shouldPost(receipts: Set<String>, lastPosted: LimitAlert?): Boolean =
    receipt !in receipts && lastPosted != this

internal fun exceededLimits(day: LocalDate, settings: Settings, rows: List<DailyScrollStats>): List<LimitAlert> {
    if (!settings.onboarding || !settings.tracking || settings.paused) return emptyList()
    val today = rows.filter { it.date == day.toString() }
    return (listOf(LimitScope.Overall) + settings.appLimits.keys).mapNotNull { scope ->
        if (scope.packageId != null && scope.packageId !in settings.apps) return@mapNotNull null
        val metres = scope.metres(settings) ?: return@mapNotNull null
        if (metres !in limitRange || scope.distance(today) < metres * MICROMETRES_PER_METRE) return@mapNotNull null
        LimitAlert(scope, metres, day)
    }
}
