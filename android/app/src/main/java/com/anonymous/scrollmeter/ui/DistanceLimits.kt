package com.anonymous.scrollmeter.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.anonymous.scrollmeter.LIMIT_CHANNEL
import com.anonymous.scrollmeter.ScrollMeterApp
import com.anonymous.scrollmeter.data.*
import com.anonymous.scrollmeter.formatDistance
import com.anonymous.scrollmeter.limitNotificationsAllowed

@Composable
internal fun LimitPanel(config: Settings, prefs: Preferences, live: List<DailyScrollStats>) {
    var editing by rememberSaveable { mutableStateOf(false) }
    Panel {
        Section("Daily distance limits")
        LimitScope.entries.forEach { scope ->
            val limit = scope.metres(config)
            val distance = scope.distance(live)
            Detail(scope.label, if (limit == null) "Off" else "${formatDistance(distance)} / $limit m")
            if (limit != null) {
                val maximum = limit * MICROMETRES_PER_METRE
                LinearProgressIndicator(
                    progress = { (distance.toFloat() / maximum).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(4.dp),
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    color = if (distance > maximum) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                )
                if (distance > maximum) Body("Limit exceeded")
            }
        }
        Body(if (config.limitAlerts) "Daily alerts on" else "Daily alerts off")
        if (config.limitAlerts) NotificationAccess()
        OutlinedButton(onClick = { editing = true }) { Text("Edit limits and alerts") }
    }
    if (editing) LimitDialog(config, prefs) { editing = false }
}

@Composable
internal fun LimitDialog(config: Settings, prefs: Preferences, dismiss: () -> Unit) {
    val context = LocalContext.current
    var overall by rememberSaveable { mutableStateOf(config.dailyLimitMetres.toString()) }
    var instagram by rememberSaveable { mutableStateOf(config.instagramLimitMetres?.toString().orEmpty()) }
    var youtube by rememberSaveable { mutableStateOf(config.youtubeLimitMetres?.toString().orEmpty()) }
    var facebook by rememberSaveable { mutableStateOf(config.facebookLimitMetres?.toString().orEmpty()) }
    var alerts by rememberSaveable { mutableStateOf(config.limitAlerts) }
    var denied by rememberSaveable { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        denied = !granted
        if (granted) {
            (context.applicationContext as ScrollMeterApp).limitNotifier.refreshPermission()
            dismiss()
        }
    }
    val valid = overall.toIntOrNull() in limitRange &&
        listOf(instagram, youtube, facebook).all { it.isEmpty() || it.toIntOrNull() in limitRange }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("Daily distance limits") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Body("Enter 1 to 10,000 metres. Leave an app blank to turn off its limit.")
                LimitInput("Overall", overall, required = true) { overall = it }
                LimitInput("Instagram", instagram) { instagram = it }
                LimitInput("YouTube", youtube) { youtube = it }
                LimitInput("Facebook", facebook) { facebook = it }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Limit alerts", Modifier.weight(1f))
                    Switch(alerts, { alerts = it }, Modifier.semantics { contentDescription = "Limit alerts" })
                }
                Body("One alert per exceeded limit each day. Only selected apps are tracked. Tracking continues after you pass a limit.")
                if (alerts && (config.limitAlerts || denied)) NotificationAccess()
            }
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = {
                prefs.saveLimits(overall.toInt(), instagram.toIntOrNull(), youtube.toIntOrNull(),
                    facebook.toIntOrNull(), alerts)
                if (alerts && !config.limitAlerts && !denied && Build.VERSION.SDK_INT >= 33 &&
                    context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else dismiss()
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text(if (denied) "Close" else "Cancel") } },
    )
}

@Composable
private fun LimitInput(label: String, value: String, required: Boolean = false, change: (String) -> Unit) {
    OutlinedTextField(
        value = value, onValueChange = { if (it.length <= 5 && it.all(Char::isDigit)) change(it) },
        label = { Text(label) }, suffix = { Text("m") }, singleLine = true,
        isError = (required || value.isNotEmpty()) && value.toIntOrNull() !in limitRange,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun NotificationAccess() {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(context.limitNotificationsAllowed()) }
    LifecycleResumeEffect(context) {
        allowed = context.limitNotificationsAllowed()
        onPauseOrDispose { }
    }
    if (!allowed) {
        Body("Android is blocking alerts. Your limits still work on the dashboard.")
        TextButton(onClick = {
            val manager = context.getSystemService(android.app.NotificationManager::class.java)
            val action = if (manager.areNotificationsEnabled()) AndroidSettings.ACTION_CHANNEL_NOTIFICATION_SETTINGS
                else AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS
            val intent = Intent(action).putExtra(AndroidSettings.EXTRA_APP_PACKAGE, context.packageName)
                .putExtra(AndroidSettings.EXTRA_CHANNEL_ID, LIMIT_CHANNEL)
            try {
                context.startActivity(intent)
            } catch (_: android.content.ActivityNotFoundException) {
                context.startActivity(Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    android.net.Uri.parse("package:${context.packageName}")))
            }
        }) { Text("Open notification settings") }
    }
}
