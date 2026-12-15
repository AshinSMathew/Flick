package com.anonymous.scrollmeter.ui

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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.anonymous.scrollmeter.formatDistance
import com.anonymous.scrollmeter.tracking.appName
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

private val shortDate = DateTimeFormatter.ofPattern("d MMM")
private val fullDay = DateTimeFormatter.ofPattern("EEEE, d MMM")
private val initial = DateTimeFormatter.ofPattern("EEEEE")
private val palette = listOf(Color(0xFF447CFF), Color(0xFF22B8CB), Color(0xFF4BCC81), Color(0xFFA1A8B6))


@Composable
internal fun History(data: DashboardData, previous: Long) {
    val c = MaterialTheme.colorScheme
    val week = data.week
    var index by rememberSaveable(data.today.toString()) { mutableIntStateOf(week.indexOf(data.today)) }
    val selected = week[index]
    val distance = data.totals[selected] ?: 0L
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
        Text(formatDistance(previous + data.weeklyDistance), style = meterType.headlineLarge,
            fontWeight = FontWeight.SemiBold, color = c.primary)
        HorizontalDivider(color = c.outlineVariant)
        Detail("This week", formatDistance(data.weeklyDistance))
    }
    Panel {
        Section("Weekly distance")
        Body("${week.first().format(shortDate)} – ${week.last().format(shortDate)}")
        WeeklyBars(data, apps, ::color, selected) { index = it }
        HorizontalDivider(color = c.outlineVariant)
        Detail(selected.format(fullDay), formatDistance(distance))
        if (distance == 0L) Body("No scrolling recorded for this day.")
        else {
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
                    val label = if (future) "Upcoming" else formatDistance(total)
                    Column(Modifier.weight(1f).selectable(active, enabled = !future, role = Role.RadioButton) { select(i) }
                        .semantics { contentDescription = "${day.format(fullDay)}, $label" },
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.height(height), contentAlignment = Alignment.BottomCenter) {
                            if (total > 0L) {
                                val barHeight = (height * (total.toFloat() / peak)).coerceAtLeast(4.dp)
                                Canvas(Modifier.width(14.dp).height(barHeight).clip(CircleShape)) {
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
