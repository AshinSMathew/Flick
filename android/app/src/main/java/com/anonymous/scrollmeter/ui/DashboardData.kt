package com.anonymous.scrollmeter.ui

import com.anonymous.scrollmeter.data.DailyScrollStats
import com.anonymous.scrollmeter.tracking.appName
import java.time.LocalDate

internal data class DashboardData(
    val today: LocalDate,
    val current: Map<String, Long>,
    val totals: Map<LocalDate, Long>,
    val week: List<LocalDate>,
    val byApp: Map<String, Map<LocalDate, Long>>,
    val limit: Long,
) {
    val total = totals[today] ?: 0L
    val within = totals.count { (day, value) -> day < today && value in 1..limit }
    val recentWithin = (1L..7L).count { (totals[today.minusDays(it)] ?: 0L) in 1..limit }
    val recorded = (1L..7L).count { (totals[today.minusDays(it)] ?: 0L) > 0L }
}

internal fun dashboardData(
    today: LocalDate, saved: List<DailyScrollStats>, live: List<DailyScrollStats>, limitMetres: Int,
): DashboardData {
    val date = today.toString()
    val todayRows = live.filter { it.date == date }
    val rows = saved.filter { it.date < date } + todayRows
    val week = (6L downTo 0L).map { today.minusDays(it) }
    fun daily(data: List<DailyScrollStats>) = data.groupBy { LocalDate.parse(it.date) }
        .mapValues { (_, entries) -> entries.sumOf { it.total } }
    val current = todayRows.groupBy { appName(it.packageId) }
        .mapValues { (_, entries) -> entries.sumOf { it.total } }
    val weekStart = week.first().toString()
    val byApp = rows.filter { it.date >= weekStart }.groupBy { appName(it.packageId) }
        .mapValues { (_, entries) -> daily(entries) }
    return DashboardData(today, current, daily(rows), week, byApp, limitMetres * 1_000_000L)
}
