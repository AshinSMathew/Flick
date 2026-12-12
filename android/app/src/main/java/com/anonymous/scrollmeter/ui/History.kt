package com.anonymous.scrollmeter.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.anonymous.scrollmeter.data.DailyScrollStats
import com.anonymous.scrollmeter.formatDistance
import com.anonymous.scrollmeter.tracking.appName
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private val dateFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)

private enum class HistoryRange(val label: String) {
    Daily("Daily"), Weekly("Weekly"), Monthly("Monthly"), All("All time"),
}

@Composable
internal fun History(today: LocalDate, saved: List<DailyScrollStats>, live: List<DailyScrollStats>) {
    var range by rememberSaveable { mutableStateOf(HistoryRange.Weekly) }
    var anchorDay by rememberSaveable { mutableStateOf<String?>(null) }
    val anchor = anchorDay?.let { LocalDate.parse(it) } ?: today
    val records = saved.filter { it.date != today.toString() } + live
    val first = records.minOfOrNull { it.date }?.let { LocalDate.parse(it) } ?: today
    val from = when (range) {
        HistoryRange.Daily -> anchor
        HistoryRange.Weekly -> anchor.minusDays(6)
        HistoryRange.Monthly -> anchor.withDayOfMonth(1)
        HistoryRange.All -> first
    }
    val to = when (range) {
        HistoryRange.Monthly -> minOf(today, anchor.withDayOfMonth(anchor.lengthOfMonth()))
        HistoryRange.All -> maxOf(today, records.maxOfOrNull { LocalDate.parse(it.date) } ?: today)
        else -> anchor
    }
    val rows = records.filter { it.date in from.toString()..to.toString() }
    val daily = rows.groupBy { it.date }.mapValues { (_, stats) -> stats.sumOf { it.total } }.toSortedMap()
    val total = daily.values.sum()
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        HistoryRange.entries.forEach { item ->
            FilterChip(range == item, { range = item; anchorDay = null }, { Text(item.label) })
        }
    }
    if (range != HistoryRange.All) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(enabled = from > first, onClick = {
                anchorDay = when (range) {
                    HistoryRange.Daily -> anchor.minusDays(1)
                    HistoryRange.Weekly -> anchor.minusWeeks(1)
                    HistoryRange.Monthly -> anchor.minusMonths(1).withDayOfMonth(1)
                    HistoryRange.All -> anchor
                }.toString()
            }) { Text("Earlier") }
            Text(if (from == to) from.format(dateFormat) else "${from.format(dateFormat)} – ${to.format(dateFormat)}",
                modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            TextButton(enabled = to < today, onClick = {
                anchorDay = minOf(today, when (range) {
                    HistoryRange.Daily -> anchor.plusDays(1)
                    HistoryRange.Weekly -> anchor.plusWeeks(1)
                    HistoryRange.Monthly -> anchor.plusMonths(1).withDayOfMonth(1)
                    HistoryRange.All -> today
                }).toString()
            }) { Text("Later") }
        }
    }
    Panel {
        Section("Total distance")
        Text(formatDistance(total), style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.SemiBold)
        val days = (to.toEpochDay() - from.toEpochDay() + 1).coerceAtLeast(1)
        Detail("Daily average", formatDistance(total / days))
        Detail("Highest day", formatDistance(daily.values.maxOrNull() ?: 0))
    }
    Panel {
        Section("Daily distance")
        if (range == HistoryRange.All && to.toEpochDay() - from.toEpochDay() > 30) {
            Body("Most recent 31 days")
        }
        val chartStart = maxOf(from, to.minusDays(30))
        val dateCount = (to.toEpochDay() - chartStart.toEpochDay()).toInt().coerceAtLeast(0)
        Chart((0..dateCount).map {
            val day = chartStart.plusDays(it.toLong())
            day.dayOfMonth.toString() to (daily[day.toString()] ?: 0L)
        })
    }
    Panel {
        Section("By app")
        if (rows.isEmpty()) Body("No recordings in this range.")
        rows.groupBy { appName(it.packageId) }.entries.sortedByDescending { (_, values) -> values.sumOf { it.total } }
            .forEach { (name, values) -> DistanceRow(name, values.sumOf { it.total }, total) }
    }
    Panel {
        Section("Daily records")
        if (daily.isEmpty()) Body("Your recorded days will appear here.")
        daily.entries.reversed().forEach { (date, value) ->
            TextButton(onClick = { range = HistoryRange.Daily; anchorDay = date }) {
                Text(LocalDate.parse(date).format(dateFormat) + "  ·  " + formatDistance(value))
            }
        }
    }
}

@Composable
private fun Chart(values: List<Pair<String, Long>>) {
    val max = (values.maxOfOrNull { it.second } ?: 0).coerceAtLeast(1)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (values.size > 14) 2.dp else 5.dp)) {
        values.forEachIndexed { index, (label, distance) ->
            Column(Modifier.weight(1f).semantics { contentDescription = "$label, ${formatDistance(distance)}" },
                horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().height(76.dp), contentAlignment = Alignment.BottomCenter) {
                    val height = if (distance == 0L) 2.dp else (76f * distance / max).coerceAtLeast(3f).dp
                    Box(Modifier.widthIn(max = 20.dp).fillMaxWidth().height(height)
                        .background(if (distance == 0L) MaterialTheme.colorScheme.surfaceVariant
                        else if (index == values.lastIndex) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary, RoundedCornerShape(4.dp)))
                }
                if (values.size <= 7 || index % 7 == 0) {
                    Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
            }
        }
    }
}
