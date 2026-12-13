package com.anonymous.scrollmeter.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anonymous.scrollmeter.BuildConfig
import com.anonymous.scrollmeter.updates.Updates
import java.text.DateFormat
import java.util.Date

@Composable
private fun GitHubReleaseButton() {
    val context = LocalContext.current
    var failed by remember { mutableStateOf(false) }
    Column {
        Button(onClick = {
            val page = Uri.parse("https://github.com/AshinSMathew/ScrollMeter/releases/latest")
            failed = runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, page)) }.isFailure
        }) { Text("Open GitHub release") }
        if (failed) Body("Open github.com/AshinSMathew/ScrollMeter/releases in a browser.")
    }
}

private const val DEBUG_INFO = "This debug build uses a different signing key. To get in-app updates, install the GitHub release. Uninstalling this build erases its statistics and settings."

@Composable
internal fun UpdatePanel(updates: Updates) {
    val s by updates.state.collectAsStateWithLifecycle()
    Panel {
        SettingSection(Mark.Download, "Software update")
        Detail(if (BuildConfig.DEBUG) "Debug version" else "Current version", s.installed.ifEmpty { "—" })
        if (BuildConfig.DEBUG) {
            Body(DEBUG_INFO)
            GitHubReleaseButton()
        }
        Body("Last checked " + if (s.last == 0L) "· Never" else
            DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(s.last)))
        Toggle("Automatic update checks", s.auto, updates::toggle)
        Body("Check GitHub when you open Scroll Meter, up to once a day.")
        if (s.message.isNotBlank()) Body(s.message)
        s.release?.let {
            TextButton(onClick = updates::show, enabled = !s.busy) { Text("Update available · ${it.name}") }
        }
        OutlinedButton(onClick = { updates.check() }, enabled = !s.busy) { Text("Check for updates") }
    }
}

private fun size(bytes: Long) = "%.2f MB".format(bytes / 1000000.0)

@Composable
internal fun UpdateDialog(updates: Updates) {
    val s by updates.state.collectAsStateWithLifecycle()
    val r = s.release ?: return
    if (!s.visible) return
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(false) }
    LifecycleResumeEffect(s.ready) {
        allowed = s.ready && context.packageManager.canRequestPackageInstalls()
        onPauseOrDispose { }
    }
    AlertDialog(
        onDismissRequest = { if (!s.busy) updates.later() },
        title = { Text("Update available") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Detail("Latest version", r.name)
                Detail("Installed", s.installed)
                r.size?.let { Detail("Download", size(it)) }
                Section("Release notes")
                Body(r.notes)
                if (BuildConfig.DEBUG) Body(DEBUG_INFO)
                if (s.ready && !allowed) Body("Android needs permission for Scroll Meter to open this APK. Allow installs from this source, then return here and tap Install. Android will ask for confirmation.")
                if (s.message.isNotEmpty()) Body(s.message)
                s.bytes?.let { bytes ->
                    val total = s.total
                    if (total == null) {
                        LinearProgressIndicator()
                        Body(size(bytes))
                    } else {
                        LinearProgressIndicator(progress = { bytes.toFloat() / total })
                        Body("${bytes * 100 / total}% · ${size(bytes)} / ${size(total)}")
                    }
                }
            }
        },
        confirmButton = {
            if (BuildConfig.DEBUG) {
                GitHubReleaseButton()
            } else if (!s.busy) {
                Button(onClick = { if (s.ready) updates.install(context) else updates.start() }) {
                    Text(when {
                        s.ready -> if (allowed) "Install" else "Open Android settings"
                        s.message.isNotEmpty() -> "Retry"
                        else -> "Download and install"
                    })
                }
            }
        },
        dismissButton = {
            if (s.bytes != null) TextButton(onClick = { updates.cancel() }) { Text("Cancel download") }
            else if (!s.busy) TextButton(onClick = updates::later) { Text("Remind me later") }
        },
    )
}
