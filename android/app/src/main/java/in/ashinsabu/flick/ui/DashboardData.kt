package `in`.ashinsabu.flick.ui

import `in`.ashinsabu.flick.data.DailyScrollStats
import java.time.LocalDate
import `in`.ashinsabu.flick.weekStart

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
    weeksBack: Int = 0, baselines: Map<LocalDate, Long> = emptyMap(),
): DashboardData {
    val date = today.toString()
    val todayRows = live.filter { it.date == date }
    val start = today.weekStart().minusWeeks(weeksBack.coerceIn(0,2).toLong())
    val week = (0L..6L).map(start::plusDays)
    val weekStart = start.toString()
    val end = start.plusWeeks(1).toString()
    val rows = saved.filter { it.date >= weekStart && it.date < end && it.date < date } +
        todayRows.filter { date < end }
    fun daily(data: List<DailyScrollStats>) = data.groupBy { LocalDate.parse(it.date) }
        .mapValues { (_, entries) -> entries.sumOf { it.total } }
    val current = todayRows.groupBy { it.packageId }
        .mapValues { (_, entries) -> entries.sumOf { it.total } }
    val byApp = rows.groupBy { it.packageId }
        .mapValues { (_, entries) -> daily(entries) }
    val totals = daily(rows).toMutableMap()
    for (day in week) if (day <= today && day in baselines) {
        totals[day] = (totals[day] ?: 0L) + baselines.getValue(day)
    }
    return DashboardData(today, current, totals, week, byApp, limitMetres * 1_000_000L)
}
