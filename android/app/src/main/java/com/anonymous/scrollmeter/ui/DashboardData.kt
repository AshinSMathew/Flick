package com.anonymous.scrollmeter.ui

import com.anonymous.scrollmeter.data.DailyScrollStats
import com.anonymous.scrollmeter.tracking.appName
import java.time.LocalDate
import com.anonymous.scrollmeter.weekStart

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
    val recorded = totals.count { (day, value) -> day < today && value > 0 }
    val weeklyDistance = totals.values.sum()
}

internal fun dashboardData(
    today: LocalDate, saved: List<DailyScrollStats>, live: List<DailyScrollStats>, limitMetres: Int,
): DashboardData {
    val date = today.toString()
    val todayRows = live.filter { it.date == date }
    val start = today.weekStart()
    val week = (0L..6L).map(start::plusDays)
    val weekStart = start.toString()
    val rows = saved.filter { it.date >= weekStart && it.date < date } + todayRows
    fun daily(data: List<DailyScrollStats>) = data.groupBy { LocalDate.parse(it.date) }
        .mapValues { (_, entries) -> entries.sumOf { it.total } }
    val current = todayRows.groupBy { appName(it.packageId) }
        .mapValues { (_, entries) -> entries.sumOf { it.total } }
    val byApp = rows.groupBy { appName(it.packageId) }
        .mapValues { (_, entries) -> daily(entries) }
    return DashboardData(today, current, daily(rows), week, byApp, limitMetres * 1_000_000L)
}
