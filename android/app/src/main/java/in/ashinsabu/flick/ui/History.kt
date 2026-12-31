package `in`.ashinsabu.flick.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.style.TextAlign
import `in`.ashinsabu.flick.data.DailyScrollStats
import `in`.ashinsabu.flick.weekStart
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import `in`.ashinsabu.flick.formatDistance
import `in`.ashinsabu.flick.tracking.appName
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

private val shortDate = DateTimeFormatter.ofPattern("d MMM")
private val fullDay = DateTimeFormatter.ofPattern("EEEE, d MMM")
private val initial = DateTimeFormatter.ofPattern("EEEEE")
private val palette = listOf(Color(0xFF447CFF), Color(0xFF22B8CB), Color(0xFF4BCC81), Color(0xFFA1A8B6))


@Composable
internal fun History(today: LocalDate, rows: List<DailyScrollStats>, live: List<DailyScrollStats>,
                     baselines: Map<LocalDate, Long>, lifetime: Long, previousWeek: Boolean = false) {
    val c = MaterialTheme.colorScheme
    val weeks = remember(today, rows, live, baselines) {
        (0..2).map { dashboardData(today, rows, live, 0, it, baselines) }
            // A zero baseline records an app launch, not a past week of scrolling.
            .filterIndexed { offset, week -> offset == 0 || week.weeklyDistance > 0 }
    }
    var page by rememberSaveable(today.weekStart().toString()) { mutableIntStateOf(if (previousWeek) 1 else 0) }
    val position = page.coerceIn(weeks.indices)
    val data = weeks[position]
    val week = data.week
    var index by rememberSaveable(week.first().toString(), today.toString()) { mutableIntStateOf(-1) }
    val selected = week.getOrNull(index)?.takeIf { it in data.totals } ?: data.totals.keys.maxOrNull()
    val distance = selected?.let { data.totals.getValue(it) }
    val apps = data.byApp.keys.sortedByDescending { data.byApp.getValue(it).values.sum() }
    val catalog = LocalCatalog.current
    val colors = remember(apps) {
        apps.mapIndexed { index, id ->
            id to (palette.getOrNull(index) ?: Color.hsv((index * 137.508f) % 360f, 0.63f, 0.86f))
        }.toMap()
    }
    fun color(id: String) = colors.getValue(id)

    Panel {
        Section("Total distance")
        Text(formatDistance(lifetime), style = meterType.headlineLarge,
            fontWeight = FontWeight.SemiBold, color = c.primary)
        HorizontalDivider(color = c.outlineVariant)
        if (data.totals.isNotEmpty()) {
            val label = when (week.first()) {
                today.weekStart() -> "This week"
                today.weekStart().minusWeeks(1) -> "Last week"
                else -> "Two weeks ago"
            }
            Detail(label, formatDistance(data.weeklyDistance))
        }
    }
    Panel {
        Section("Weekly distance")
        val range = "${week.first().format(shortDate)} – ${week.last().format(shortDate)}"
        if (weeks.size == 1) Body(range)
        else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            WeekArrow(true, position < weeks.lastIndex) { page = position + 1 }
            Text(range, Modifier.weight(1f), textAlign = TextAlign.Center, style = meterType.bodyMedium)
            WeekArrow(false, position > 0) { page = position - 1 }
        }
        if (selected == null || distance == null) {
            Body("No scrolling recorded yet.")
            return@Panel
        }
        WeeklyBars(data, apps, ::color, selected) { index = it }
        HorizontalDivider(color = c.outlineVariant)
        Detail(selected.format(fullDay), formatDistance(distance))
        if (distance == 0L) Body("No scrolling recorded for this day.")
        else {
            if ((baselines[selected] ?: 0L) > 0L) Body("Some app details are unavailable.")
            apps.sortedByDescending { data.byApp[it]?.get(selected) ?: 0L }.forEach { name ->
                val value = data.byApp[name]?.get(selected) ?: 0L
                if (value > 0) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.size(10.dp).background(color(name), CircleShape))
                        AppIcon(name)
                        Column(Modifier.weight(1f)) {
                            Text(catalog[name] ?: appName(name))
                            Text(formatDistance(value), style = meterType.bodyMedium, color = c.onSurfaceVariant)
                        }
                        val share = (100.0 * value / distance).roundToInt()
                        Text(if (share == 0) "<1%" else "$share%", style = meterType.titleMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun WeekArrow(previous: Boolean, enabled: Boolean, move: () -> Unit) {
    IconButton(move, Modifier.size(48.dp).semantics {
        contentDescription = if (previous) "Previous week" else "Next week"
    }, enabled = enabled) {
        Glyph(Mark.Arrow, modifier = Modifier.size(20.dp).rotate(if (previous) 180f else 0f))
    }
}

@Composable
private fun WeeklyBars(
    data: DashboardData, apps: List<String>, color: (String) -> Color,
    selected: LocalDate, select: (Int) -> Unit,
) {
    val c = MaterialTheme.colorScheme
    val peak = data.totals.values.maxOrNull()?.coerceAtLeast(1L) ?: 1_000_000L
    val height = 156.dp
    Row(Modifier.fillMaxWidth().selectableGroup()) {
        Box(Modifier.weight(1f).padding(top = 10.dp)) {
            Column(Modifier.fillMaxWidth().height(height), verticalArrangement = Arrangement.SpaceBetween) {
                repeat(3) { HorizontalDivider(color = c.outlineVariant) }
            }
            Row(Modifier.fillMaxWidth()) {
                data.week.forEachIndexed { i, day ->
                    val active = selected == day
                    val future = day > data.today
                    val total = data.totals[day] ?: 0L
                    val available = day in data.totals
                    val label = if (future) "Upcoming" else if (available) formatDistance(total) else "Unavailable"
                    Column(Modifier.weight(1f).selectable(active, enabled = available, role = Role.RadioButton) { select(i) }
                        .semantics { contentDescription = "${day.format(fullDay)}, $label" },
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.height(height), contentAlignment = Alignment.BottomCenter) {
                            if (total > 0L) {
                                val barHeight = (height * (total.toFloat() / peak)).coerceAtLeast(4.dp)
                                Canvas(Modifier.width(14.dp).height(barHeight).clip(CircleShape)) {
                                    drawRect(c.outlineVariant)
                                    var bottom = size.height
                                    for (name in apps) {
                                        val value = data.byApp[name]?.get(day) ?: continue
                                        val h = size.height * value / total
                                        bottom -= h
                                        drawRect(color(name), Offset(0f, bottom), Size(size.width, h))
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Box(Modifier.size(30.dp).background(if (active) c.primary else Color.Transparent, CircleShape),
                            contentAlignment = Alignment.Center) {
                            Text(day.format(initial), style = meterType.labelMedium,
                                color = if (active) c.onPrimary else if (!available) c.outline else c.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        Column(Modifier.padding(start = 6.dp).height(height + 20.dp), verticalArrangement = Arrangement.SpaceBetween) {
            listOf(formatDistance(peak), formatDistance(peak / 2), "0").forEach {
                Text(it, style = meterType.labelSmall, color = c.onSurfaceVariant)
            }
        }
    }
}
