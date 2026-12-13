package com.anonymous.scrollmeter.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.anonymous.scrollmeter.BuildConfig
import com.anonymous.scrollmeter.R
import com.anonymous.scrollmeter.TrackingStatus
import com.anonymous.scrollmeter.data.Preferences
import com.anonymous.scrollmeter.data.Settings
import com.anonymous.scrollmeter.data.ThemeChoice
import com.anonymous.scrollmeter.formatDistance
import com.anonymous.scrollmeter.tracking.appName
import com.anonymous.scrollmeter.tracking.supportedApps
import java.text.NumberFormat
import java.text.ParsePosition

private const val disclosure = "Scroll Meter observes supported scrolling events and uses app identifiers and numerical scrolling metadata. It does not collect passwords, messages, captions, or other personal content. Statistics stay on this device. You can turn tracking off at any time. Scroll Meter is an activity tracker."

@Composable
internal fun Onboarding(installed: Set<String>, enabled: Boolean, connected: Boolean, open: () -> Unit, prefs: Preferences) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    var selectedPackages by rememberSaveable { mutableStateOf<List<String>>(arrayListOf()) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically)) {
        Image(painterResource(R.mipmap.ic_launcher_round), "Scroll Meter", Modifier.size(64.dp))
        when (step) {
            0 -> {
                Text("Scroll Meter", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.SemiBold)
                Body("See how far you scroll each day and which apps account for the distance.")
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
                AppSelection(installed, selectedPackages.toSet()) { packageId, value ->
                    val chosen = selectedPackages.toSet()
                    selectedPackages = ArrayList(if (value) chosen + packageId else chosen - packageId)
                }
                Button(onClick = { prefs.complete(selectedPackages.toSet().intersect(installed)) }) { Text("Finish setup") }
                TextButton(onClick = { step = 1 }) { Text("Back") }
            }
        }
    }
}

@Composable
internal fun SettingSection(icon: Mark, title: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Glyph(icon, MaterialTheme.colorScheme.primary)
        Section(title)
    }
}

@Composable
internal fun SettingsScreen(
    updates: com.anonymous.scrollmeter.updates.Updates,
    config: Settings, enabled: Boolean, status: TrackingStatus, prefs: Preferences,
    installed: Set<String>, accessibility: () -> Unit, clear: () -> Unit,
) {
    var showDelete by rememberSaveable { mutableStateOf(false) }
    var showCalibration by rememberSaveable { mutableStateOf(false) }
    var showDisclosure by rememberSaveable { mutableStateOf(false) }
    Panel {
        SettingSection(Mark.Widget, "Floating widget")
        Toggle("Show floating widget", config.overlay) { prefs.overlay(it) }
        Body(when {
            !config.overlay -> "Turn this on to show the counter again in your selected apps."
            !config.tracking -> "Enable tracking below to display the counter."
            !status.connected -> "Enable Scroll Meter in Android accessibility settings to display the counter."
            config.apps.isEmpty() -> "Select an app below to display the counter."
            else -> "The counter appears when you open a selected app."
        })
        if (config.overlay) {
            SliderSetting("Size", config.size, .8f..1.3f) { prefs.size(it) }
            SliderSetting("Opacity", config.opacity, .55f..1f) { prefs.opacity(it) }
            TextButton(onClick = { prefs.position(1f, .15f) }) { Text("Reset widget position") }
        }
    }
    Panel {
        SettingSection(Mark.Target, "Tracking")
        Toggle("Enable tracking", config.tracking) { prefs.tracking(it) }
        Body(trackingLabel(config, enabled, status))
        OutlinedButton(onClick = { showDisclosure = true }) { Text("Open Accessibility Settings") }
        AppSelection(installed, config.apps) { id, value -> prefs.select(id, value) }
    }
    Panel {
        SettingSection(Mark.Ruler, "Measurement")
        Body("Feeds use Android’s reported scroll movement. Confirmed page changes use an estimate of the usable screen height. Scroll Meter measures content travel.")
        Body(config.calibration?.let { "Portrait calibration · %.1f cm".format(it) }
            ?: "Automatic physical screen measurement")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { showCalibration = true }) { Text("Calibrate") }
            if (config.calibration != null) TextButton(onClick = { prefs.calibration(null) }) { Text("Use automatic") }
        }
    }
    Panel {
        SettingSection(Mark.Appearance, "Appearance")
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
    UpdatePanel(updates)
    Panel {
        SettingSection(Mark.Lock, "Local data")
        Body("Daily app distances stay on this device for the current week only. Each Sunday they roll into a single cumulative total. Scroll Meter works offline and excludes its records from backup. It connects to GitHub only to check for and download updates.")
        TextButton(onClick = { showDelete = true }) { Text("Delete all statistics", color = MaterialTheme.colorScheme.error) }
    }
    if (BuildConfig.DEBUG) Panel {
        SettingSection(Mark.Stats, "Diagnostics")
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
        text = { Text("This permanently clears this week’s history and your total distance.") },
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
private fun AppSelection(available: Set<String>, selected: Set<String>, change: (String, Boolean) -> Unit) {
    if (available.isEmpty()) Body("No supported apps installed.")
    supportedApps.forEach { app ->
        if (app.packageId !in available) return@forEach
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(app.name, Modifier.weight(1f))
            Switch(app.packageId in selected,
                onCheckedChange = { change(app.packageId, it) },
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
internal fun Toggle(label: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
        .toggleable(checked, role = Role.Switch, onValueChange = change),
        verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked, onCheckedChange = null)
    }
}

internal fun trackingLabel(prefs: Settings, enabled: Boolean, status: TrackingStatus): String = when {
    !status.connected && !enabled -> "Accessibility permission required"
    !status.connected -> "Service disconnected"
    !prefs.tracking -> "Tracking disabled"
    prefs.paused -> "Tracking paused"
    prefs.apps.isEmpty() -> "Choose apps to start tracking"
    else -> "Tracking active"
}
