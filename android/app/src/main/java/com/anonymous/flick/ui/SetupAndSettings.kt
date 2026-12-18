package com.anonymous.flick.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.stateDescription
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.anonymous.flick.R
import com.anonymous.flick.TrackingStatus
import com.anonymous.flick.data.Preferences
import com.anonymous.flick.data.Settings
import com.anonymous.flick.data.ThemeChoice

private const val disclosure = "Accessibility uses app names and scroll events to measure distance. Screen content stays private. Sharing with circles or the Global Leaderboard is optional. Turn access off anytime."

@Composable
internal fun NameSetup(prefs: Preferences, config: Settings) {
    val upgrading = config.onboarding
    var name by rememberSaveable { mutableStateOf(config.username) }
    var code by rememberSaveable { mutableStateOf(config.countryCode) }
    val context = LocalContext.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        (context.applicationContext as com.anonymous.flick.FlickApp).limitNotifier.refreshPermission()
        prefs.saveProfile(name, code)
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically)) {
        Image(painterResource(R.mipmap.ic_launcher_round), null, Modifier.size(64.dp))
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineLarge)
        Body(if (upgrading) "Complete your profile. Existing circle names stay the same."
            else "What should friends call you?")
        OutlinedTextField(name, { name = it.take(24) }, Modifier.fillMaxWidth(),
            label = { Text("Your name") }, singleLine = true,
            supportingText = { Text("2–24 letters, numbers, dots, dashes or underscores") })
        CountryDropdown(code) { code = it }
        Button(enabled = code.isNotEmpty() && name.trim().matches(Regex("[A-Za-z0-9_.-]{2,24}")), onClick = {
            if (config.username.isEmpty() && Build.VERSION.SDK_INT >= 33 &&
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else prefs.saveProfile(name, code)
        }) { Text(if (upgrading) "Continue" else "Get started") }
    }
}

@Composable
internal fun Onboarding(installed: Set<String>, enabled: Boolean, connected: Boolean, open: () -> Unit, prefs: Preferences) {
    var step by rememberSaveable { mutableIntStateOf(1) }
    var selectedPackages by rememberSaveable { mutableStateOf<List<String>>(arrayListOf()) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically)) {
        Image(painterResource(R.mipmap.ic_launcher_round), stringResource(R.string.app_name), Modifier.size(64.dp))
        when (step) {
            1 -> {
                Text("Set up accessibility", style = MaterialTheme.typography.headlineMedium)
                Body(disclosure)
                Body(when {
                    connected -> "Connected."
                    enabled -> "Connecting…"
                    else -> stringResource(R.string.enable_accessibility, stringResource(R.string.app_name))
                })
                if (!connected) Button(onClick = open) { Text("Enable accessibility") }
                if (enabled || connected) Button(onClick = { step = 2 }) { Text("Choose apps") }
                TextButton(onClick = { step = 2 }) { Text("Set up later") }
            }
            else -> {
                Text("Choose apps to track", style = MaterialTheme.typography.headlineMedium)
                AppSelection(installed, selectedPackages.toSet()) { selectedPackages = ArrayList(it) }
                Button(onClick = { prefs.complete(selectedPackages.toSet().intersect(installed)) }) { Text("Finish setup") }
                TextButton(onClick = { step = 1 }) { Text("Back") }
            }
        }
    }
}

@Composable
internal fun ExpandablePanel(title: String, icon: Mark? = null, open: Boolean = false,
                             content: @Composable ColumnScope.() -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(open) }
    Panel {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }
            .clickable(role = Role.Button) { expanded = !expanded },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (icon != null) Glyph(icon, MaterialTheme.colorScheme.primary)
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Glyph(Mark.Arrow, modifier = Modifier.size(20.dp).rotate(if (expanded) 270f else 90f))
        }
        if (expanded) content()
    }
}

@Composable
internal fun SettingsScreen(
    config: Settings, enabled: Boolean, status: TrackingStatus, prefs: Preferences,
    installed: Set<String>, accessibility: () -> Unit,
) {
    var showDisclosure by rememberSaveable { mutableStateOf(false) }
    ExpandablePanel("Floating widget", Mark.Widget) {
        Toggle("Show floating widget", config.overlay) { prefs.overlay(it) }
        Body(when {
            !config.overlay -> "Widget hidden."
            !config.tracking -> "Enable tracking first."
            !status.connected -> "Enable accessibility first."
            config.apps.isEmpty() -> "Choose apps below."
            else -> "Visible in tracked apps."
        })
        if (config.overlay) {
            SliderSetting("Size", config.size, .8f..1.3f) { prefs.size(it) }
            SliderSetting("Opacity", config.opacity, .55f..1f) { prefs.opacity(it) }
            TextButton(onClick = { prefs.position(1f, .15f) }) { Text("Reset widget position") }
        }
    }
    ExpandablePanel("Tracking", Mark.Target) {
        Toggle("Enable tracking", config.tracking) { prefs.tracking(it) }
        Body(trackingLabel(config, enabled, status))
        OutlinedButton(onClick = { showDisclosure = true }) { Text("Open Accessibility Settings") }
        AppSelection(installed, config.apps) { prefs.select(it) }
    }
    ExpandablePanel("Appearance", Mark.Appearance) {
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
    ExpandablePanel("Profile", Mark.Friends) { ProfileEditor(config, prefs) }
    if (showDisclosure) AlertDialog(
        onDismissRequest = { showDisclosure = false }, title = { Text("Accessibility access") },
        text = { Text(disclosure) },
        confirmButton = { TextButton(onClick = { showDisclosure = false; accessibility() }) { Text("Open settings") } },
        dismissButton = { TextButton(onClick = { showDisclosure = false }) { Text("Cancel") } },
    )
}

@Composable
private fun ProfileEditor(config: Settings, prefs: Preferences) {
    var draft by rememberSaveable(config.username) { mutableStateOf(config.username) }
    var code by rememberSaveable(config.countryCode) { mutableStateOf(config.countryCode) }
    OutlinedTextField(draft, { draft = it.take(24) }, Modifier.fillMaxWidth(), singleLine = true,
        label = { Text("Username") })
    CountryDropdown(code) { code = it }
    val changed = draft.trim() != config.username || code != config.countryCode
    Button(onClick = { prefs.saveProfile(draft, code) },
        enabled = changed && code.isNotEmpty() && draft.trim().matches(Regex("[A-Za-z0-9_.-]{2,24}"))) {
        Text("Save")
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
