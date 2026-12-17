package com.anonymous.scrollmeter.data

import com.anonymous.scrollmeter.tracking.INSTAGRAM
import com.anonymous.scrollmeter.tracking.FACEBOOK
import com.anonymous.scrollmeter.tracking.FACEBOOK_LITE
import com.anonymous.scrollmeter.tracking.YOUTUBE
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class DistanceLimitsTest {
    private val day = LocalDate.of(2026, 12, 31)
    private val enabled = Settings(onboarding = true, apps = setOf(INSTAGRAM, YOUTUBE),
        dailyLimitMetres = 100, appLimits = mapOf(LimitScope.Instagram to 60, LimitScope.YouTube to 40))

    private fun row(id: String, metres: Int, extra: Long = 0L, date: LocalDate = day): DailyScrollStats {
        val amount = metres * MICROMETRES_PER_METRE + extra
        return DailyScrollStats(date.toString(), id, amount, amount, 0, 0)
    }

    @Test fun facebookHasAnIndependentOptionalLimitAndContributesToOverall() {
        val config = enabled.copy(apps = enabled.apps + FACEBOOK, appLimits = enabled.appLimits + (LimitScope.Facebook to 10))
        val rows = listOf(row(FACEBOOK, 10, 1), row(INSTAGRAM, 59), row(YOUTUBE, 31))
        val alerts = exceededLimits(day, config, rows)
        assertEquals(listOf("Overall", "Facebook"), alerts.map { it.scope.label })
        assertEquals(2, alerts.distinctBy { it.receipt }.size)
        assertTrue(exceededLimits(day, config.copy(apps = enabled.apps), rows.take(1)).isEmpty())
        assertTrue(exceededLimits(day, config.copy(appLimits = enabled.appLimits), rows.take(1)).isEmpty())
    }

    @Test fun facebookAndLiteKeepSeparateTotalsAndAlerts() {
        val config = enabled.copy(apps = setOf(FACEBOOK, FACEBOOK_LITE),
            appLimits = mapOf(LimitScope.Facebook to 10, LimitScope.FacebookLite to 10))
        val rows = listOf(row(FACEBOOK, 11), row(FACEBOOK_LITE, 12))
        val alerts = exceededLimits(day, config, rows)
        assertEquals(listOf("Facebook", "Facebook Lite"), alerts.map { it.scope.label })
        assertEquals(2, alerts.distinctBy { it.receipt }.size)
        assertEquals(12 * MICROMETRES_PER_METRE, LimitScope.FacebookLite.distance(rows))
        assertEquals(23 * MICROMETRES_PER_METRE, LimitScope.Overall.distance(rows))
    }

    @Test fun anyTrackedAppAlertsAtExactLimit() {
        val app = LimitScope("org.example.reader")
        val config = enabled.copy(apps=setOf(app.packageId!!), appLimits=mapOf(app to 100))
        assertEquals(listOf(LimitScope.Overall, app),
            exceededLimits(day, config, listOf(row(app.packageId!!, 100))).map { it.scope })
    }

    @Test fun oneMicrometreOverCanTriggerTwoIndependentAlerts() {
        val alerts = exceededLimits(day, enabled, listOf(row(INSTAGRAM, 59), row(YOUTUBE, 41, 1)))
        assertEquals(listOf(LimitScope.Overall, LimitScope.YouTube), alerts.map { it.scope })
        assertEquals(2, alerts.map { it.receipt }.distinct().size)
    }

    @Test fun individualLimitWorksBelowTheOverallLimit() {
        val alerts = exceededLimits(day, enabled, listOf(row(INSTAGRAM, 61)))
        assertEquals(LimitScope.Instagram, alerts.single().scope)
        assertEquals(60, alerts.single().metres)
    }

    @Test fun disabledAppsAndBlankLimitsAreSkipped() {
        val config = enabled.copy(apps = setOf(YOUTUBE), appLimits = enabled.appLimits - LimitScope.YouTube)
        assertTrue(exceededLimits(day, config, listOf(row(INSTAGRAM, 61))).isEmpty())
        assertTrue(exceededLimits(day, config, listOf(row(YOUTUBE, 45))).isEmpty())
    }

    @Test fun noAlertsBeforeConsentOrWhenPaused() {
        val rows = listOf(row(INSTAGRAM, 101))
        for (settings in listOf(enabled.copy(onboarding = false),
            enabled.copy(paused = true), enabled.copy(tracking = false), Settings())) {
            assertTrue(exceededLimits(day, settings, rows).isEmpty())
        }
    }

    @Test fun newDayIgnoresOldRowsAndStartsFresh() {
        val tomorrow = day.plusDays(1)
        val rows = listOf(row(INSTAGRAM, 65), row(INSTAGRAM, 62, date = tomorrow))
        val first = exceededLimits(day, enabled, rows).single()
        val second = exceededLimits(tomorrow, enabled, rows).single()
        assertNotEquals(first.receipt, second.receipt)
        assertTrue(exceededLimits(tomorrow, enabled, rows.take(1)).isEmpty())
    }

    @Test fun dismissedAlertsStayQuietAcrossRestartsWithoutMutingOtherLimits() {
        val alerts = exceededLimits(day, enabled, listOf(row(INSTAGRAM, 101)))
        val overall = alerts.first { it.scope == LimitScope.Overall }
        val instagram = alerts.first { it.scope == LimitScope.Instagram }
        val receipts = setOf(overall.receipt)
        assertFalse(overall.shouldPost(emptySet(), overall))
        assertFalse(overall.shouldPost(receipts, null))
        assertTrue(instagram.shouldPost(receipts, null))
        assertTrue(overall.copy(day = day.plusDays(1)).shouldPost(receipts, overall))
        assertTrue(overall.copy(metres = 200).shouldPost(receipts, overall))
    }

    @Test fun highLimitsUseLongArithmetic() {
        val config = enabled.copy(dailyLimitMetres = 10000, appLimits = enabled.appLimits - LimitScope.Instagram)
        assertTrue(exceededLimits(day, config, listOf(row(INSTAGRAM, 9999))).isEmpty())
        assertEquals(10000, exceededLimits(day, config, listOf(row(INSTAGRAM, 10000, 1))).single().metres)
    }
}
