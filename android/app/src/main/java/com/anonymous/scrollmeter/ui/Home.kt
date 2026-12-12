package com.anonymous.scrollmeter.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anonymous.scrollmeter.R
import com.anonymous.scrollmeter.TrackingStatus
import com.anonymous.scrollmeter.data.DailyScrollStats
import com.anonymous.scrollmeter.data.Preferences
import com.anonymous.scrollmeter.data.Settings
import com.anonymous.scrollmeter.formatDistance
import com.anonymous.scrollmeter.tracking.supportedApps
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
internal fun Home(
    today: LocalDate, rows: List<DailyScrollStats>, live: List<DailyScrollStats>, prefs: Settings,
    enabled: Boolean, status: TrackingStatus, preferences: Preferences, openSettings: () -> Unit,
) {
    val data = remember(today, rows, live, prefs.dailyLimitMetres) {
        dashboardData(today, rows, live, prefs.dailyLimitMetres)
    }
    var editing by rememberSaveable { mutableStateOf(false) }
    val apps = supportedApps.filter { app ->
        app.packages.any { it in prefs.apps } || app.name in data.byApp
    }.map { it.name }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(today.format(DateTimeFormatter.ofPattern("EEEE, d MMMM")),
                style = meterType.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Scroll Meter", style = meterType.headlineLarge)
        }
        Image(painterResource(R.mipmap.ic_launcher_round), null, Modifier.size(48.dp))
    }

    val meter: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            DistanceDial(data) { editing = true }
            val ready = status.connected && prefs.tracking && prefs.apps.isNotEmpty()
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).background(if (ready && !prefs.paused) MaterialTheme.colorScheme.secondary
                    else MaterialTheme.colorScheme.outline, CircleShape))
                Spacer(Modifier.width(8.dp))
                Text(trackingLabel(prefs, enabled, status), Modifier.weight(1f), style = meterType.bodySmall)
                TextButton(onClick = { if (ready) preferences.pause(!prefs.paused) else openSettings() }) {
                    Glyph(when { !ready -> Mark.Settings; prefs.paused -> Mark.Play; else -> Mark.Pause })
                    Spacer(Modifier.width(4.dp))
                    Text(when { !ready -> "Set up"; prefs.paused -> "Resume"; else -> "Pause" })
                }
            }
            if (status.limited) Body("This screen provides limited scroll data.")
            if (status.overlayError) Body("Android couldn’t display the floating counter.")
            Summary(data)
        }
    }
    val chart: @Composable () -> Unit = {
        Weekly(data, apps)
        Insight(data)
    }
    val ranking: @Composable () -> Unit = {
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { Section("Today by app") }
                TextButton(onClick = openSettings) { Text("Manage") }
            }
            val listed = apps.filter { name -> name in data.current ||
                supportedApps.any { it.name == name && it.packages.any(prefs.apps::contains) } }
            if (listed.isEmpty()) Body("Choose apps to start measuring.")
            listed.sortedByDescending { data.current[it] ?: 0 }.forEach { name ->
                DistanceRow(name, data.current[name] ?: 0, data.total)
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val gap = Arrangement.spacedBy(20.dp)
        if (maxWidth >= 640.dp && LocalDensity.current.fontScale < 1.4f) {
            Row(horizontalArrangement = gap) {
                Column(Modifier.weight(1f), verticalArrangement = gap) { meter(); ranking() }
                Column(Modifier.weight(1f), verticalArrangement = gap) { chart(); Milestones(data) { editing = true } }
            }
        } else {
            Column(verticalArrangement = gap) { meter(); chart(); ranking(); Milestones(data) { editing = true } }
        }
    }
    if (editing) LimitDialog(prefs.dailyLimitMetres, { editing = false }) {
        preferences.dailyLimit(it)
        editing = false
    }
}

@Composable
private fun DistanceDial(data: DashboardData, edit: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val fraction = (data.total.toFloat() / data.limit).coerceIn(0f, 1f)
    val progress = remember { Animatable(0f) }
    LaunchedEffect(fraction) {
        progress.animateTo(fraction, tween(480, easing = CubicBezierEasing(.22f, 1f, .36f, 1f)))
    }
    val number = formatDistance(data.total)
    val limit = "${data.limit / 1_000_000} m"
    val largeText = LocalDensity.current.fontScale > 1.35f
    BoxWithConstraints(Modifier.widthIn(max = 304.dp).fillMaxWidth().aspectRatio(1f)
        .clip(CircleShape).clickable(onClickLabel = "Edit daily limit", onClick = edit)
        .semantics(mergeDescendants = true) {
            progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
        }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val radius = size.minDimension / 2
            val width = radius * .102f
            val r = radius - width / 2 - 2.dp.toPx()
            val origin = center - Offset(r,r)
            val bounds = Size(r * 2, r * 2)
            val amount = progress.value
            drawCircle(c.surface, r, center)
            drawCircle(c.surfaceVariant, r, center, style = Stroke(width))
            if (amount > 0f) {
                rotate(-90f) {
                    drawArc(Brush.sweepGradient(listOf(c.primary.copy(alpha = .72f), c.primary, c.primary)),
                        0f, 360f * amount, false, origin, bounds, style = Stroke(width, cap = StrokeCap.Round))
                }
                rotate(amount * 360f) {
                    drawCircle(c.background, width * .23f, Offset(center.x, center.y - r))
                }
            }
            repeat(60) { i ->
                val major = i % 5 == 0
                val y = center.y - r + width
                rotate(i * 6f) {
                    drawLine(if (major && i < amount * 60) c.primary else c.outline.copy(alpha = if (major) .9f else .44f),
                        Offset(center.x, y), Offset(center.x, y + if (major) 8.dp.toPx() else 4.dp.toPx()),
                        if (major) 1.6.dp.toPx() else 1.dp.toPx())
                }
            }
        }
        val scale = LocalDensity.current.fontScale
        val numeralSize = minOf(52f, maxWidth.value * 1.17f / number.length / scale)
        Column(Modifier.fillMaxWidth(.72f), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (!largeText) Text("Scrolled today", style = meterType.labelMedium, color = c.onSurfaceVariant)
            Text(number, style = meterType.displayLarge.copy(fontSize = numeralSize.sp,
                lineHeight = (numeralSize * 1.14f).sp), maxLines = 1)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Limit $limit", style = meterType.labelMedium, color = c.primary)
                Glyph(Mark.Arrow, c.primary, Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun Summary(data: DashboardData) {
    val c = MaterialTheme.colorScheme
    val items = listOf(
        Triple(Mark.Ruler, "Yesterday", formatDistance(data.totals[data.today.minusDays(1)] ?: 0)),
        Triple(Mark.Calendar, "Last 7 days", formatDistance(data.week.sumOf { data.totals[it] ?: 0L })),
        Triple(Mark.Apps, "Apps today", data.current.count { it.value > 0 }.toString()),
    )
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { (mark, label, value) ->
            Column(Modifier.weight(1f).fillMaxHeight().border(1.dp, c.outlineVariant, RoundedCornerShape(12.dp))
                .padding(vertical = 12.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Glyph(mark, c.secondary)
                Text(value, style = meterType.titleSmall)
                Text(label, style = meterType.labelSmall, color = c.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun Weekly(data: DashboardData, apps: List<String>) {
    val c = MaterialTheme.colorScheme
    var chosen by rememberSaveable { mutableStateOf("All") }
    val active = chosen.takeIf { it in apps } ?: "All"
    val totals = data.byApp[active] ?: data.totals
    val peak = data.week.maxOf { totals[it] ?: 0L }.coerceAtLeast(1L)
    var selected by rememberSaveable(data.today.toString()) { mutableIntStateOf(6) }
    val day = data.week[selected]
    Panel {
        Section("Weekly distance")
        if (apps.isNotEmpty()) {
            Row(Modifier.horizontalScroll(rememberScrollState()).background(c.background, RoundedCornerShape(12.dp))
                .padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                (listOf("All") + apps).forEach { label ->
                    val on = label == active
                    Box(Modifier.clip(RoundedCornerShape(8.dp)).background(if (on) c.primary else Color.Transparent)
                        .selectable(on, role = Role.Tab, onClick = { chosen = label })
                        .heightIn(min = 40.dp).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                        Text(label, style = meterType.labelMedium, color = if (on) c.onPrimary else c.onSurfaceVariant)
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (day == data.today) "Today" else day.format(DateTimeFormatter.ofPattern("EEE, d MMM")),
                Modifier.weight(1f), color = c.onSurfaceVariant, style = meterType.bodySmall)
            Text(formatDistance(totals[day] ?: 0), style = meterType.titleMedium)
        }
        Row(Modifier.fillMaxWidth().drawBehind {
            for (i in 0..3) {
                val y = i * 96.dp.toPx() / 3
                drawLine(c.outlineVariant, Offset(0f,y), Offset(size.width,y), 1f)
            }
        }) {
            data.week.forEachIndexed { index, date ->
                val distance = totals[date] ?: 0L
                val current = index == selected
                val label = date.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, Locale.getDefault())
                Column(Modifier.weight(1f).selectable(current) { selected = index }.semantics {
                    contentDescription = "$date, ${formatDistance(distance)}"
                }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.height(96.dp), contentAlignment = Alignment.BottomCenter) {
                        Box(Modifier.width(20.dp).height((96f * distance / peak).coerceAtLeast(2f).dp)
                            .background(when {
                                distance == 0L -> c.outline
                                date == data.today -> c.primary
                                current -> c.secondary
                                else -> c.tertiary
                            }, RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)))
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(label, style = meterType.labelSmall, maxLines = 1,
                        color = if (current) c.primary else c.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun Insight(data: DashboardData) {
    val c = MaterialTheme.colorScheme
    val top = data.current.maxByOrNull { it.value }
    val ratio = if (data.total == 0L) 0f else (top?.value ?: 0).toFloat() / data.total
    Panel {
        Section("Scroll patterns")
        if (top == null || data.total == 0L) Body("Your most used app will appear after your first scroll.")
        else {
            Body("${top.key} accounts for ${(ratio * 100).toInt()}% of today’s distance.")
            LinearProgressIndicator(progress = { ratio }, modifier = Modifier.fillMaxWidth(),
                color = c.secondary, trackColor = c.surfaceVariant)
            Body("About %.1f lengths of a 105 m football pitch in total.".format(data.total / 105_000_000.0))
        }
    }
}

@Composable
private fun Milestones(data: DashboardData, edit: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Panel {
        Section("Days within your limit")
        Text("${data.recentWithin} of 7 days", style = meterType.headlineMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (i in 7L downTo 1L) {
                val value = data.totals[data.today.minusDays(i)] ?: 0L
                Box(Modifier.weight(1f).height(8.dp).background(when {
                    value == 0L -> c.surfaceVariant
                    value <= data.limit -> c.primary
                    else -> c.outline
                }, RoundedCornerShape(4.dp)))
            }
        }
        Body("Last seven complete days · ${data.recorded} recorded. Days without data don’t count.")
        Button(onClick = edit, shape = RoundedCornerShape(12.dp)) {
            Glyph(Mark.Target)
            Spacer(Modifier.width(8.dp))
            Text("Edit daily limit")
        }
    }
    Panel {
        Section("Milestones")
        Body("Recorded days within your current limit, across all history.")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(1, 7, 30).forEach { days ->
                val earned = data.within >= days
                Column(Modifier.weight(1f).background(c.surfaceContainer, RoundedCornerShape(12.dp))
                    .padding(vertical = 16.dp).semantics { stateDescription = if (earned) "Earned" else "Locked" },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Glyph(if (earned) Mark.Check else Mark.Lock, if (earned) c.primary else c.outline)
                    Text(if (days == 1) "1 day" else "$days days", style = meterType.labelMedium,
                        color = if (earned) c.onSurface else c.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun LimitDialog(current: Int, dismiss: () -> Unit, save: (Int) -> Unit) {
    var input by rememberSaveable { mutableStateOf(current.toString()) }
    val metres = input.toIntOrNull()
    AlertDialog(onDismissRequest = dismiss, title = { Text("Daily scroll limit") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Body("The ring shows how much of this distance you’ve scrolled. Tracking continues after you reach the limit.")
                OutlinedTextField(input, { input = it.filter(Char::isDigit).take(5) },
                    label = { Text("Metres") }, singleLine = true, supportingText = { Text("1 to 10,000 m") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            }
        }, confirmButton = {
            TextButton(enabled = metres != null && metres in 1..10000,
                onClick = { metres?.let(save) }) { Text("Save") }
        }, dismissButton = { TextButton(onClick = dismiss) { Text("Cancel") } })
}
