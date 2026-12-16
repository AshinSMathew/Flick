package com.anonymous.scrollmeter.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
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
import androidx.compose.ui.unit.dp
import com.anonymous.scrollmeter.R
import com.anonymous.scrollmeter.TrackingStatus
import com.anonymous.scrollmeter.data.Preferences
import com.anonymous.scrollmeter.data.Settings
import com.anonymous.scrollmeter.data.ThemeChoice

private const val disclosure = "Scroll Meter observes supported scrolling events and uses app identifiers and numerical scrolling metadata. It does not collect passwords, messages, captions, or other personal content. Per-app statistics stay on this device. Friend Circle optionally shares daily totals. You can turn tracking off at any time. Scroll Meter is an activity tracker."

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
                AppSelection(installed, selectedPackages.toSet()) { selectedPackages = ArrayList(it) }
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
    installed: Set<String>, accessibility: () -> Unit,
) {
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
        AppSelection(installed, config.apps) { prefs.select(it) }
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
    if (showDisclosure) AlertDialog(
        onDismissRequest = { showDisclosure = false }, title = { Text("Accessibility access") },
        text = { Text(disclosure) },
        confirmButton = { TextButton(onClick = { showDisclosure = false; accessibility() }) { Text("Open settings") } },
        dismissButton = { TextButton(onClick = { showDisclosure = false }) { Text("Cancel") } },
    )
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
