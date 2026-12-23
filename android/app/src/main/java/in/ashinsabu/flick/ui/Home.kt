package `in`.ashinsabu.flick.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.ashinsabu.flick.R
import `in`.ashinsabu.flick.TrackingStatus
import `in`.ashinsabu.flick.data.DailyScrollStats
import `in`.ashinsabu.flick.data.Preferences
import `in`.ashinsabu.flick.data.Settings
import `in`.ashinsabu.flick.formatDistance
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Composable
internal fun Home(
    installed: Set<String>, today: LocalDate, rows: List<DailyScrollStats>, live: List<DailyScrollStats>, prefs: Settings,
    enabled: Boolean, status: TrackingStatus, preferences: Preferences, openSettings: () -> Unit,
) {
    val data = remember(today, rows, live, prefs.dailyLimitMetres) {
        dashboardData(today, rows, live, prefs.dailyLimitMetres)
    }
    var editing by rememberSaveable { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(today.format(DateTimeFormatter.ofPattern("EEEE, d MMMM")),
                style = meterType.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.app_name), style = meterType.headlineLarge)
        }
        Image(painterResource(R.mipmap.ic_launcher_round), null, Modifier.size(48.dp))
    }

    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DistanceDial(data) { editing = true }
        val ready = status.connected && prefs.accessibilityConsent == true && prefs.tracking && prefs.apps.isNotEmpty()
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
    ScrollJourney(prefs.journeyRoute)
    if (editing) LimitDialog(prefs, preferences, installed) { editing = false }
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
        Triple(Mark.Ruler, "Yesterday", if (data.today == data.week.first()) "—" else formatDistance(data.totals[data.today.minusDays(1)] ?: 0)),
        Triple(Mark.Calendar, "This week", formatDistance(data.weeklyDistance)),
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
