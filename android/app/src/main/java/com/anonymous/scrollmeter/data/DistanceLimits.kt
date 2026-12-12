package com.anonymous.scrollmeter.data

import com.anonymous.scrollmeter.tracking.INSTAGRAM
import com.anonymous.scrollmeter.tracking.FACEBOOK
import com.anonymous.scrollmeter.tracking.FACEBOOK_LITE
import com.anonymous.scrollmeter.tracking.YOUTUBE
import com.anonymous.scrollmeter.tracking.appName
import java.time.LocalDate

const val MICROMETRES_PER_METRE = 1_000_000L
val limitRange = 1..10_000

enum class LimitScope(val packageId: String?, val notificationId: Int) {
    Overall(null, 701), Instagram(INSTAGRAM, 702), YouTube(YOUTUBE, 703),
    Facebook(FACEBOOK, 704), FacebookLite(FACEBOOK_LITE, 705);

    val label get() = packageId?.let(::appName) ?: "Overall"

    fun metres(settings: Settings): Int? = when (this) {
        Overall -> settings.dailyLimitMetres
        Instagram -> settings.instagramLimitMetres
        YouTube -> settings.youtubeLimitMetres
        Facebook -> settings.facebookLimitMetres
        FacebookLite -> settings.facebookLiteLimitMetres
    }

    fun distance(rows: List<DailyScrollStats>): Long =
        rows.sumOf { if (packageId == null || it.packageId == packageId) it.total else 0L }
}

data class LimitAlert(val scope: LimitScope, val metres: Int, val day: LocalDate) {
    val receipt get() = "$day/${scope.notificationId}/$metres"
}

// Keep separate receipts for each configured threshold. Raising a limit allows
// a new alert, while switching back to a threshold already reported stays quiet.
internal fun LimitAlert.shouldPost(receipts: Set<String>, lastPosted: LimitAlert?): Boolean =
    receipt !in receipts && lastPosted != this

internal fun exceededLimits(day: LocalDate, settings: Settings, rows: List<DailyScrollStats>): List<LimitAlert> {
    if (!settings.limitAlerts || !settings.onboarding || !settings.tracking || settings.paused) return emptyList()
    val today = rows.filter { it.date == day.toString() }
    return LimitScope.entries.mapNotNull { scope ->
        if (scope.packageId != null && scope.packageId !in settings.apps) return@mapNotNull null
        val metres = scope.metres(settings) ?: return@mapNotNull null
        if (metres !in limitRange || scope.distance(today) <= metres * MICROMETRES_PER_METRE) return@mapNotNull null
        LimitAlert(scope, metres, day)
    }
}
