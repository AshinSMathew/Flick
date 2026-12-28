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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.unit.dp
import `in`.ashinsabu.flick.formatDistance
import `in`.ashinsabu.flick.tracking.appName
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.style.TextAlign
import `in`.ashinsabu.flick.data.DailyScrollStats
import `in`.ashinsabu.flick.weekStart

private val shortDate = DateTimeFormatter.ofPattern("d MMM")
private val fullDay = DateTimeFormatter.ofPattern("EEEE, d MMM")
private val initial = DateTimeFormatter.ofPattern("EEEEE")
private val palette = listOf(Color(0xFF447CFF), Color(0xFF22B8CB), Color(0xFF4BCC81), Color(0xFFA1A8B6))


@Composable
internal fun History(today: LocalDate, rows: List<DailyScrollStats>, live: List<DailyScrollStats>,
                     baselines: Map<LocalDate,Long>, lifetime: Long) {
    val c = MaterialTheme.colorScheme
    var back by rememberSaveable(today.weekStart().toString()) { mutableIntStateOf(0) }
    val data = remember(today, rows, live, back, baselines) {
        dashboardData(today, rows, live, 0, back, baselines)
    }
    val week = data.week
    val elapsed = week.filter { it <= today }
    var selectedDay by rememberSaveable(week.first().toString(), today.toString()) { mutableStateOf("") }
    val selected = elapsed.find { it.toString() == selectedDay } ?: data.totals.keys.maxOrNull() ?: elapsed.last()
    val apps = data.byApp.keys.sortedByDescending { data.byApp.getValue(it).values.sum() }
    val catalog = LocalCatalog.current
    val colors = remember(apps) {
        apps.mapIndexed { index, id ->
            id to (palette.getOrNull(index) ?: Color.hsv((index * 137.508f) % 360f, 0.63f, 0.86f))
        }.toMap()
    }
    fun color(id: String) = colors.getValue(id)

    fun label(id: String) = catalog[id] ?: appName(id)
    val complete = data.totals.size == elapsed.size
    val appDetails = elapsed.none { (baselines[it] ?: 0L) > 0L }
    Panel {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            WeekArrow(true, back < 2) { back = (back+1).coerceAtMost(2) }
            Text("${week.first().format(shortDate)} – ${week.last().format(shortDate)}",
                Modifier.weight(1f), textAlign = TextAlign.Center, style = meterType.titleSmall)
            WeekArrow(false, back > 0) { back = (back-1).coerceAtLeast(0) }
        }
        if (data.totals.isEmpty()) {
            Body("No history recorded for this week.")
            Body("Daily history appears as activity is recorded.")
        } else {
            Text(formatDistance(data.weeklyDistance), style = meterType.headlineLarge, color = c.primary)
            Body(if (complete) "Weekly distance" else "Partial week · ${data.totals.size} of ${elapsed.size} days available")
            key(week.first()) {
                var visible by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) { visible = true }
                val reveal by animateFloatAsState(if (visible) 1f else .6f, tween(150), label = "Week")
                Box(Modifier.graphicsLayer { alpha = reveal }) {
                    WeeklyBars(data, apps, ::color, selected) { selectedDay = week[it].toString() }
                }
            }
            Detail("Daily average", if (complete) formatDistance(data.weeklyDistance / elapsed.size) else "Incomplete")
            Detail("Active days", data.recorded.toString())
            if (data.recorded > 0) {
                Detail("Highest day", data.totals.maxBy { it.value }.key.format(fullDay))
                Detail("Most scrolled", if (appDetails && apps.isNotEmpty()) label(apps.first()) else "Unavailable")
            }
        }
        Detail("Lifetime distance", formatDistance(lifetime))
    }
    if (data.totals.isNotEmpty()) Panel {
        Section("Daily breakdown")
        for (day in elapsed) {
            val distance = data.totals[day]
            val ranked = apps.mapNotNull { id ->
                data.byApp[id]?.get(day)?.takeIf { it > 0 }?.let { id to it }
            }.sortedByDescending { it.second }
            val active = selected == day
            Column(Modifier.fillMaxWidth().clickable(enabled = distance != null) {
                selectedDay = day.toString()
            }.heightIn(min = 48.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(day.format(fullDay), style = meterType.titleMedium, color = if (active) c.primary else c.onSurface)
                Body(distance?.let(::formatDistance) ?: "History unavailable")
                if ((baselines[day] ?: 0L) > 0L) Body("Some app details are unavailable.")
                if (distance != null && distance > 0) {
                    for ((id,value) in if (active) ranked else ranked.take(1)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(Modifier.size(8.dp).background(color(id), CircleShape))
                            AppIcon(id)
                            Column(Modifier.weight(1f)) {
                                Text(label(id), style = meterType.bodyMedium)
                                if (active && id == ranked.first().first && (baselines[day] ?: 0L) == 0L)
                                    Text("Most scrolled", style = meterType.labelSmall, color = c.primary)
                                Body(formatDistance(value))
                            }
                            if (active) Text(if (value.toDouble()/distance < .001) "<0.1%" else
                                "%.1f%%".format(100.0*value/distance), style = meterType.labelMedium)
                        }
                    }
                }
            }
            if (day != elapsed.last()) HorizontalDivider(color = c.outlineVariant)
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
    val peak = data.totals.values.maxOrNull()?.takeIf { it > 0L } ?: 1_000_000L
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
                    val missing = day !in data.totals
                    val label = if (future) "Upcoming" else if (missing) "Unavailable" else formatDistance(total)
                    Column(Modifier.weight(1f).selectable(active, enabled = !future && !missing, role = Role.RadioButton) { select(i) }
                        .semantics { contentDescription = "${day.format(fullDay)}, $label" },
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.height(height), contentAlignment = Alignment.BottomCenter) {
                            if (!future && total == 0L) Text(if (missing) "–" else "0", style = meterType.labelSmall)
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
                                color = if (active) c.onPrimary else if (future) c.outline else c.onSurfaceVariant)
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
