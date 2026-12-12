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
import com.anonymous.scrollmeter.limitNotificationsAllowed

@Composable
internal fun LimitDialog(config: Settings, prefs: Preferences, installed: Set<String>, dismiss: () -> Unit) {
    val context = LocalContext.current
    var overall by rememberSaveable { mutableStateOf(config.dailyLimitMetres.toString()) }
    val limits = LimitScope.entries.filter { it.packageId != null && it.packageId in installed }
        .associateWith { scope ->
            key(scope) {
                rememberSaveable { mutableStateOf(scope.metres(config)?.toString().orEmpty()) }
            }
        }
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
        limits.values.all { it.value.isEmpty() || it.value.toIntOrNull() in limitRange }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("Daily distance limits") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Body("Enter 1 to 10,000 metres. Leave an app blank to turn off its limit.")
                LimitInput("Overall", overall, required = true) { overall = it }
                limits.forEach { (scope, field) ->
                    LimitInput(scope.label, field.value) { field.value = it }
                }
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
                prefs.saveLimits(overall.toInt(), limits.mapValues { it.value.value.toIntOrNull() }, alerts)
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
