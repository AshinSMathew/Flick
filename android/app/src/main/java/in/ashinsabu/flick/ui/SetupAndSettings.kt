package `in`.ashinsabu.flick.ui

import androidx.compose.ui.text.withLink
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.rotate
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
import `in`.ashinsabu.flick.R
import `in`.ashinsabu.flick.TrackingStatus
import `in`.ashinsabu.flick.data.Preferences
import `in`.ashinsabu.flick.data.Settings
import `in`.ashinsabu.flick.data.ThemeChoice

private const val disclosure = "Flick uses Android’s Accessibility Service to estimate distance in apps you select. It checks app and window identifiers to show or hide the counter and uses vertical scroll measurements, page changes and screen size. It does not read messages or screen text.\n\nPer-app totals stay on this phone. If you join a circle or Global, Flick sends your username and completed daily totals to Supabase for rankings. Global also shares your chosen country.\n\nPause on Home or turn off tracking or accessibility in Settings. If you decline, automatic measurement and the widget stay off. You can still view saved statistics."

@Composable
internal fun TrackingDisclosure(agree: () -> Unit, decline: () -> Unit) {
    AlertDialog(onDismissRequest = decline, title = { Text("How Flick measures scrolling") },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) { Body(disclosure) } },
        confirmButton = { TextButton(agree) { Text("Agree and Continue") } },
        dismissButton = { TextButton(decline) { Text("Not Now") } })
}

@Composable
internal fun NameSetup(prefs: Preferences, config: Settings) {
    val upgrading = config.onboarding
    var name by rememberSaveable { mutableStateOf(config.username) }
    var code by rememberSaveable { mutableStateOf(config.countryCode) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically)) {
        Image(painterResource(R.mipmap.ic_launcher_round), null, Modifier.size(64.dp))
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineLarge)
        Body(if (upgrading) "Complete your profile. Existing circle names stay the same."
            else "Choose a nickname. Sharing is optional.")
        OutlinedTextField(name, { name = it.take(24) }, Modifier.fillMaxWidth(),
            label = { Text("Your name") }, singleLine = true,
            supportingText = { Text("2–24 letters, numbers, dots, dashes or underscores") })
        CountryDropdown(code) { code = it }
        Button(enabled = name.trim().matches(Regex("[A-Za-z0-9_.-]{2,24}")), onClick = {
            prefs.saveProfile(name, code)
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
                Button(onClick = {
                    prefs.consentToTracking(true)
                    step = 2
                    if (!enabled && !connected) open()
                }) { Text("Agree and Continue") }
                TextButton(onClick = { prefs.consentToTracking(false); step = 2 }) { Text("Not Now") }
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
        Toggle("Enable tracking", config.tracking && config.accessibilityConsent == true) {
            if (it && (config.accessibilityConsent != true || !enabled)) showDisclosure = true
            else prefs.tracking(it)
        }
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
    PrivacyControls()
    ExpandablePanel("Map licences", Mark.World) {
        Body("Place names and coordinates adapted from GeoNames. Flick filters and indexes the data for offline use.")
        androidx.compose.foundation.text.BasicText(androidx.compose.ui.text.buildAnnotatedString {
            withLink(androidx.compose.ui.text.LinkAnnotation.Url("https://www.geonames.org/")) { append("GeoNames") }
            append("  ·  ")
            withLink(androidx.compose.ui.text.LinkAnnotation.Url("https://creativecommons.org/licenses/by/4.0/")) {
                append("CC BY 4.0")
            }
        }, style = meterType.bodyMedium.copy(color = MaterialTheme.colorScheme.primary))
        Body("Roads and boundaries from Natural Earth (public domain).")
    }
    if (showDisclosure) TrackingDisclosure({
        showDisclosure = false
        prefs.consentToTracking(true)
        accessibility()
    }, { showDisclosure = false })
}

@Composable
private fun ProfileEditor(config: Settings, prefs: Preferences) {
    val app = androidx.compose.ui.platform.LocalContext.current.applicationContext as `in`.ashinsabu.flick.FlickApp
    val member by app.global.profile.collectAsState()
    var agreed by remember { mutableStateOf(false) }
    var draft by rememberSaveable(config.username) { mutableStateOf(config.username) }
    var code by rememberSaveable(config.countryCode) { mutableStateOf(config.countryCode) }
    OutlinedTextField(draft, { draft = it.take(24) }, Modifier.fillMaxWidth(), singleLine = true,
        label = { Text("Username") })
    CountryDropdown(code) { code = it }
    val changed = draft.trim() != config.username || code != config.countryCode
    if (changed && member != null) CommunityTerms(agreed) { agreed = it }
    Button(onClick = { prefs.saveProfile(draft, code); agreed = false },
        enabled = changed && (member == null || agreed) && draft.trim().matches(Regex("[A-Za-z0-9_.-]{2,24}"))) {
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
    prefs.accessibilityConsent != true -> "Tracking off. Set up in Settings."
    !status.connected && !enabled -> "Accessibility permission required"
    !status.connected -> "Service disconnected"
    !prefs.tracking -> "Tracking disabled"
    prefs.paused -> "Tracking paused"
    prefs.apps.isEmpty() -> "Choose apps to start tracking"
    else -> "Tracking active"
}
