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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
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
    val labels = LocalCatalog.current
    val limits = config.apps.intersect(installed).sortedBy { labels[it]?.lowercase() }.map(::LimitScope)
        .associateWith { scope ->
            key(scope) {
                rememberSaveable { mutableStateOf(scope.metres(config)?.toString().orEmpty()) }
            }
        }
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
                Body("1–10,000 metres. Blank means no app limit.")
                LimitInput("Overall", overall, required = true) { overall = it }
                limits.forEach { (scope, field) ->
                    LimitInput(labels[scope.packageId] ?: scope.label, field.value) { field.value = it }
                }
                if (denied || Build.VERSION.SDK_INT < 33 || context.getSystemService(android.app.NotificationManager::class.java).areNotificationsEnabled()) NotificationAccess()
            }
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = {
                prefs.saveLimits(overall.toInt(), limits.mapValues { it.value.value.toIntOrNull() })
                if (!denied && Build.VERSION.SDK_INT >= 33 &&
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
