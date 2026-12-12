package com.anonymous.scrollmeter.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anonymous.scrollmeter.BuildConfig
import com.anonymous.scrollmeter.R
import com.anonymous.scrollmeter.ScrollMeterApp
import com.anonymous.scrollmeter.TrackingStatus
import com.anonymous.scrollmeter.data.DailyScrollStats
import com.anonymous.scrollmeter.data.Preferences
import com.anonymous.scrollmeter.data.Settings
import com.anonymous.scrollmeter.data.ThemeChoice
import com.anonymous.scrollmeter.formatDistance
import com.anonymous.scrollmeter.tracking.appName
import com.anonymous.scrollmeter.tracking.supportedApps
import kotlinx.coroutines.flow.StateFlow
import java.text.NumberFormat
import java.text.ParsePosition
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private val darkColors = darkColorScheme(
    primary = Color(0xFFB8F36B), onPrimary = Color(0xFF203600),
    background = Color(0xFF101210), surface = Color(0xFF191D19), onSurface = Color(0xFFF5F5F5),
    onSurfaceVariant = Color(0xFFAAB4AC), outline = Color(0xFF657166),
    surfaceVariant = Color(0xFF2B322C), onBackground = Color(0xFFF5F5F5),
    secondaryContainer = Color(0xFF293C20), onSecondaryContainer = Color(0xFFC3E3AD),
)
private val lightColors = lightColorScheme(
    primary = Color(0xFF386419), onPrimary = Color.White,
    background = Color(0xFFF5F7F1), surface = Color(0xFFFFFFFF), onSurface = Color(0xFF1A2219),
    onSurfaceVariant = Color(0xFF4A5649), outline = Color(0xFF657562),
    surfaceVariant = Color(0xFFE3EBDD), onBackground = Color(0xFF1A2219),
    secondaryContainer = Color(0xFFDDECD2), onSecondaryContainer = Color(0xFF233C18),
)
private const val disclosure = "Scroll Meter observes supported scrolling events and uses app identifiers and numerical scrolling metadata. It does not collect passwords, messages, captions, or other personal content. Statistics stay on this device. You can turn tracking off at any time. Scroll Meter is an activity tracker."
private val dateFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)

@Composable
fun ScrollMeter(app: ScrollMeterApp, permission: StateFlow<Boolean>, openAccessibility: () -> Unit) {
    val settings by app.preferences.state.collectAsStateWithLifecycle()
    val prefsError by app.preferences.error.collectAsStateWithLifecycle()
    val storageError by app.stats.error.collectAsStateWithLifecycle()
    val connected by app.status.collectAsStateWithLifecycle()
    val enabled by permission.collectAsStateWithLifecycle()
    val today by app.today.collectAsStateWithLifecycle()
    val rows by app.stats.rows.collectAsStateWithLifecycle()
    val live by app.stats.todayRows.collectAsStateWithLifecycle()
    val config = settings
    val dark = when (config?.theme) {
        ThemeChoice.Dark -> true
        ThemeChoice.Light -> false
        else -> isSystemInDarkTheme()
    }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val tabs = listOf("Home", "History", "Settings")
    MaterialTheme(colorScheme = if (dark) darkColors else lightColors) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                if (config?.onboarding == true) {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        tabs.forEachIndexed { index, title ->
                            NavigationBarItem(
                                selected = index == tab, onClick = { tab = index },
                                icon = { Text(listOf("⌂", "▥", "⚙")[index], style = MaterialTheme.typography.titleLarge) },
                                label = { Text(title) },
                            )
                        }
                    }
                }
            },
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 20.dp)) {
                if (prefsError) Text("Couldn’t access local settings.", color = MaterialTheme.colorScheme.error)
                if (storageError) Text("Couldn’t access saved statistics.", color = MaterialTheme.colorScheme.error)
                when {
                    config == null -> if (!prefsError) CircularProgressIndicator(Modifier.padding(24.dp))
                    !config.onboarding -> Onboarding(enabled, connected.connected, openAccessibility, app.preferences)
                    else -> key(tab) {
                        Column(Modifier.verticalScroll(rememberScrollState()).padding(top = 20.dp, bottom = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(18.dp)) {
                            Text(tabs[tab], style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
                            when (tab) {
                                0 -> Home(today, rows, live, config, enabled, connected, app.preferences) { tab = 2 }
                                1 -> History(today, rows, live)
                                2 -> SettingsScreen(config, enabled, connected, app.preferences, openAccessibility) {
                                    app.stats.clear()
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Onboarding(enabled: Boolean, connected: Boolean, open: () -> Unit, prefs: Preferences) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    var selectedPackages by rememberSaveable { mutableStateOf<List<String>>(arrayListOf()) }
    val context = LocalContext.current
    val installed = supportedApps.flatMap { it.installed(context.packageManager) }.toSet()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically)) {
        Image(painterResource(R.mipmap.ic_launcher_round), "Scroll Meter", Modifier.size(62.dp))
        when (step) {
            0 -> {
                Text("Scroll Meter", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
                Text("How far did you scroll today?", style = MaterialTheme.typography.titleLarge)
                Body("Scroll Meter measures how far you scroll on your favourite apps.")
                Button(onClick = { step = 1 }) { Text("Get started") }
            }
            1 -> {
                Text("Set up accessibility", style = MaterialTheme.typography.headlineMedium)
                Body(disclosure)
                Body(when {
                    connected -> "Scroll Meter is connected."
                    enabled -> "Permission is enabled. Waiting for Android to connect."
                    else -> "Tap Enable accessibility, select Scroll Meter in Android Settings, then turn on the service."
                })
                if (!connected) Button(onClick = open) { Text("Enable accessibility") }
                if (enabled || connected) Button(onClick = { step = 2 }) { Text("Choose apps") }
                TextButton(onClick = { step = 2 }) { Text("Set up later") }
            }
            else -> {
                Text("Choose apps to track", style = MaterialTheme.typography.headlineMedium)
                Body("Select the installed apps you want Scroll Meter to measure.")
                AppSelection(selectedPackages.toSet()) { packages, value ->
                    val chosen = selectedPackages.toSet()
                    selectedPackages = ArrayList(if (value) chosen + packages else chosen - packages)
                }
                Button(onClick = { prefs.complete(selectedPackages.toSet().intersect(installed)) }) { Text("Finish setup") }
                TextButton(onClick = { step = 1 }) { Text("Back") }
            }
        }
    }
}

@Composable
private fun Home(
    today: LocalDate, rows: List<DailyScrollStats>, live: List<DailyScrollStats>, prefs: Settings,
    enabled: Boolean, status: TrackingStatus, preferences: Preferences, openSettings: () -> Unit,
) {
    val total = live.sumOf { it.total }
    Panel {
        Text("TODAY’S SCROLL DISTANCE", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
        Text(formatDistance(total), style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.Bold)
        Body("How far did you scroll today?")
    }
    Panel {
        Text(trackingLabel(prefs, enabled, status), style = MaterialTheme.typography.titleMedium)
        if (status.limited) Body("Limited tracking compatibility. This screen hasn’t reported reliable scroll movement.")
        if (status.overlayError) Body("Android couldn’t display the floating counter.")
        if (!status.connected || !prefs.tracking) {
            OutlinedButton(onClick = openSettings) { Text("Tracking settings") }
        } else {
            OutlinedButton(onClick = { preferences.pause(!prefs.paused) }) {
                Text(if (prefs.paused) "Resume tracking" else "Pause tracking")
            }
        }
    }
    Panel {
        Section("By app")
        val selected = supportedApps.filter { app -> app.packages.any { it in prefs.apps } }
        if (selected.isEmpty()) {
            Body("Choose an app in Settings to start measuring.")
            TextButton(onClick = openSettings) { Text("Choose apps") }
        }
        selected.map { app ->
            app.name to live.filter { it.packageId in app.packages }.sumOf { it.total }
        }.sortedByDescending { it.second }.forEach { (name, distance) ->
            DistanceRow(name, distance, total)
        }
    }
    Panel {
        Section("Last 7 days")
        val daily = rows.groupBy { it.date }.mapValues { (_, stats) -> stats.sumOf { it.total } }
        val days = (6 downTo 0).map { today.minusDays(it.toLong()) }
        Chart(days.map { it.dayOfWeek.getDisplayName(java.time.format.TextStyle.NARROW, java.util.Locale.getDefault()) to
            (if (it == today) total else daily[it.toString()] ?: 0L) })
    }
    if (total > 0) Panel {
        Section("In perspective")
        val lengths = total / 105_000_000.0
        Body(if (lengths < 1) "About %.0f%% of a 105 m football pitch.".format(lengths * 100)
            else "About %.1f lengths of a 105 m football pitch.".format(lengths))
    }
}

private enum class Range(val label: String) {
    Daily("Daily"), Weekly("Weekly"), Monthly("Monthly"), All("All time"),
}

@Composable
private fun History(today: LocalDate, saved: List<DailyScrollStats>, live: List<DailyScrollStats>) {
    var range by rememberSaveable { mutableStateOf(Range.Weekly) }
    var anchorDay by rememberSaveable { mutableStateOf<String?>(null) }
    val anchor = anchorDay?.let { LocalDate.parse(it) } ?: today
    val records = saved.filter { it.date != today.toString() } + live
    val first = records.minOfOrNull { it.date }?.let { LocalDate.parse(it) } ?: today
    val from = when (range) {
        Range.Daily -> anchor
        Range.Weekly -> anchor.minusDays(6)
        Range.Monthly -> anchor.withDayOfMonth(1)
        Range.All -> first
    }
    val to = when (range) {
        Range.Monthly -> minOf(today, anchor.withDayOfMonth(anchor.lengthOfMonth()))
        Range.All -> maxOf(today, records.maxOfOrNull { LocalDate.parse(it.date) } ?: today)
        else -> anchor
    }
    val rows = records.filter { it.date in from.toString()..to.toString() }
    val daily = rows.groupBy { it.date }.mapValues { (_, stats) -> stats.sumOf { it.total } }.toSortedMap()
    val total = daily.values.sum()
    Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        Range.entries.forEach { item ->
            FilterChip(range == item, { range = item; anchorDay = null }, { Text(item.label) })
        }
    }
    if (range != Range.All) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(enabled = from > first, onClick = {
                anchorDay = when (range) {
                    Range.Daily -> anchor.minusDays(1)
                    Range.Weekly -> anchor.minusWeeks(1)
                    Range.Monthly -> anchor.minusMonths(1).withDayOfMonth(1)
                    Range.All -> anchor
                }.toString()
            }) { Text("Earlier") }
            Text(if (from == to) from.format(dateFormat) else "${from.format(dateFormat)} – ${to.format(dateFormat)}",
                modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            TextButton(enabled = to < today, onClick = {
                anchorDay = minOf(today, when (range) {
                    Range.Daily -> anchor.plusDays(1)
                    Range.Weekly -> anchor.plusWeeks(1)
                    Range.Monthly -> anchor.plusMonths(1).withDayOfMonth(1)
                    Range.All -> today
                }).toString()
            }) { Text("Later") }
        }
    }
    Panel {
        Section("Total distance")
        Text(formatDistance(total), style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
        val days = (to.toEpochDay() - from.toEpochDay() + 1).coerceAtLeast(1)
        Detail("Daily average", formatDistance(total / days))
        Detail("Highest day", formatDistance(daily.values.maxOrNull() ?: 0))
    }
    Panel {
        Section("Daily distance")
        if (range == Range.All && to.toEpochDay() - from.toEpochDay() > 30) {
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
            TextButton(onClick = { range = Range.Daily; anchorDay = date }) {
                Text(LocalDate.parse(date).format(dateFormat) + "  ·  " + formatDistance(value))
            }
        }
    }
}

@Composable
private fun SettingsScreen(
    config: Settings, enabled: Boolean, status: TrackingStatus, prefs: Preferences,
    accessibility: () -> Unit, clear: () -> Unit,
) {
    var showDelete by rememberSaveable { mutableStateOf(false) }
    var showCalibration by rememberSaveable { mutableStateOf(false) }
    var showDisclosure by rememberSaveable { mutableStateOf(false) }
    Panel {
        Section("Tracking")
        Toggle("Enable tracking", config.tracking) { prefs.tracking(it) }
        Body(trackingLabel(config, enabled, status))
        OutlinedButton(onClick = { showDisclosure = true }) { Text("Open Accessibility Settings") }
        AppSelection(config.apps) { packages, value -> prefs.select(packages, value) }
    }
    Panel {
        Section("Floating widget")
        Toggle("Show floating widget", config.overlay) { prefs.overlay(it) }
        SliderSetting("Size", config.size, .8f..1.3f) { prefs.size(it) }
        SliderSetting("Opacity", config.opacity, .55f..1f) { prefs.opacity(it) }
        TextButton(onClick = { prefs.position(1f, .15f) }) { Text("Reset widget position") }
    }
    Panel {
        Section("Measurement")
        Body("Feeds use Android’s reported scroll movement. Confirmed page changes use an estimate of the usable screen height. Scroll Meter measures content travel.")
        Body(config.calibration?.let { "Portrait calibration · %.1f cm".format(it) }
            ?: "Automatic physical screen measurement")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { showCalibration = true }) { Text("Calibrate") }
            if (config.calibration != null) TextButton(onClick = { prefs.calibration(null) }) { Text("Use automatic") }
        }
    }
    Panel {
        Section("Appearance")
        ThemeChoice.entries.forEach { choice ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                RadioButton(config.theme == choice, onClick = { prefs.theme(choice) })
                Text(when (choice) {
                    ThemeChoice.System -> "Follow system theme"
                    ThemeChoice.Dark -> "Dark theme"
                    ThemeChoice.Light -> "Light theme"
                })
            }
        }
    }
    Panel {
        Section("Local data")
        Body("Daily totals and settings stay on this device. Scroll Meter works offline and excludes its records from backup.")
        TextButton(onClick = { showDelete = true }) { Text("Delete all statistics", color = MaterialTheme.colorScheme.error) }
    }
    if (BuildConfig.DEBUG) Panel {
        Section("Diagnostics")
        Detail("Service", if (status.connected) "Connected" else "Disconnected")
        Detail("Foreground", status.foreground?.let(::appName) ?: "—")
        Detail("Vertical travel", status.delta?.let { "$it px" } ?: "—")
        Detail("Last page transition", status.page?.let { "${it.first} → ${it.second}" } ?: "—")
        Detail("Method", status.method ?: "—")
        Detail("Accepted / rejected", "${status.accepted} / ${status.rejected}")
        Detail("Estimated usable height", status.height?.let(::formatDistance) ?: "—")
        Detail("Overlay", if (status.overlayVisible) "Visible" else "Hidden")
    }
    if (showDelete) AlertDialog(
        onDismissRequest = { showDelete = false }, title = { Text("Delete all statistics?") },
        text = { Text("This permanently clears your recorded scrolling history.") },
        confirmButton = { TextButton(onClick = { showDelete = false; clear() }) { Text("Delete") } },
        dismissButton = { TextButton(onClick = { showDelete = false }) { Text("Cancel") } },
    )
    if (showDisclosure) AlertDialog(
        onDismissRequest = { showDisclosure = false }, title = { Text("Accessibility access") },
        text = { Text(disclosure) },
        confirmButton = { TextButton(onClick = { showDisclosure = false; accessibility() }) { Text("Open settings") } },
        dismissButton = { TextButton(onClick = { showDisclosure = false }) { Text("Cancel") } },
    )
    if (showCalibration) {
        var value by rememberSaveable { mutableStateOf(config.calibration?.toString().orEmpty()) }
        val input = value.trim()
        val parsed = input.toDoubleOrNull() ?: ParsePosition(0).let { position ->
            NumberFormat.getNumberInstance().apply { isGroupingUsed = false }.parse(input, position)
                ?.takeIf { position.index == input.length }?.toDouble()
        }
        val valid = parsed != null && parsed in 4.0..40.0
        AlertDialog(
            onDismissRequest = { showCalibration = false }, title = { Text("Calibrate screen height") },
            text = {
                OutlinedTextField(value, { value = it }, singleLine = true,
                    label = { Text("Usable portrait height in cm") },
                    supportingText = { Text("Enter a value between 4 and 40 cm.") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            },
            confirmButton = { TextButton(enabled = valid, onClick = { prefs.calibration(parsed); showCalibration = false }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { showCalibration = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun AppSelection(selected: Set<String>, change: (Set<String>, Boolean) -> Unit) {
    val context = LocalContext.current
    supportedApps.forEach { app ->
        val installed = app.installed(context.packageManager)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(app.name)
                if (installed.isEmpty()) Body("Not installed")
            }
            Switch(installed.any { it in selected }, enabled = installed.isNotEmpty(),
                onCheckedChange = { change(if (it) installed else app.packages, it) },
                modifier = Modifier.semantics { contentDescription = "Track ${app.name}" })
        }
    }
}

@Composable
private fun SliderSetting(label: String, value: Float, range: ClosedFloatingPointRange<Float>, save: (Float) -> Unit) {
    var draft by remember(value) { mutableFloatStateOf(value) }
    Detail(label, "%.0f%%".format(draft * 100))
    Slider(draft, { draft = it }, onValueChangeFinished = { save(draft) }, valueRange = range,
        modifier = Modifier.semantics { contentDescription = label })
}

@Composable
private fun Toggle(label: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked, change, Modifier.semantics { contentDescription = label })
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
                        else MaterialTheme.colorScheme.primary, RoundedCornerShape(3.dp)))
                }
                if (values.size <= 7 || index % 7 == 0) {
                    Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp), content = content)
    }
}

@Composable
private fun Section(text: String) = Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)

@Composable
private fun Body(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Detail(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun DistanceRow(label: String, value: Long, total: Long) {
    val pm = LocalContext.current.packageManager
    val icon = remember(pm, label) {
        val id = supportedApps.firstOrNull { it.name == label }?.installed(pm)?.firstOrNull()
        try {
            id?.let { pm.getApplicationIcon(it).toBitmap(96, 96).asImageBitmap() }
        } catch (_: android.content.pm.PackageManager.NameNotFoundException) {
            null
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) {
            Image(icon, contentDescription = null, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(10.dp))
        }
        Detail(label, formatDistance(value))
    }
    LinearProgressIndicator(progress = { if (total == 0L) 0f else value.toFloat() / total },
        modifier = Modifier.fillMaxWidth().height(4.dp))
}

private fun trackingLabel(prefs: Settings, enabled: Boolean, status: TrackingStatus): String = when {
    !status.connected && !enabled -> "Accessibility permission required"
    !status.connected -> "Service disconnected"
    !prefs.tracking -> "Tracking disabled"
    prefs.paused -> "Tracking paused"
    prefs.apps.isEmpty() -> "Choose apps to start tracking"
    else -> "Tracking active"
}
