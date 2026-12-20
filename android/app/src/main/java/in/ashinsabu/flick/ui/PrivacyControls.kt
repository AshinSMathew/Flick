package `in`.ashinsabu.flick.ui

import android.app.ActivityManager
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import `in`.ashinsabu.flick.FlickApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun PrivacyControls() {
    val app = LocalContext.current.applicationContext as FlickApp
    val scope = rememberCoroutineScope()
    var dialog by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    ExpandablePanel("Privacy and data", Mark.Settings) {
        TextButton({
            val intent = android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, app.packageName)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            try { app.startActivity(intent) } catch (_: android.content.ActivityNotFoundException) {
                message = "Open Android Settings → Apps → Flick → Notifications."
            }
        }) { Text("Notification settings") }
        TextButton({ dialog = "policy" }) { Text("Privacy policy") }
        TextButton({ dialog = "history" }) { Text("Clear local scroll history") }
        TextButton({ dialog = "delete" }) { Text("Delete profile and data", color = MaterialTheme.colorScheme.error) }
        Body("Support and reports • ashinsabu005@gmail.com")
        if (message.isNotBlank()) Body(message)
    }
    if (dialog == "policy") {
        val policy by produceState("Loading…") {
            value = withContext(Dispatchers.IO) {
                try { app.assets.open("03_PRIVACY_POLICY.md").bufferedReader().use { it.readText() } }
                catch (_: java.io.IOException) { "Policy unavailable. Contact ashinsabu005@gmail.com." }
            }
        }
        AlertDialog(onDismissRequest = { dialog = "" }, title = { Text("Privacy policy") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    policy.split("\n\n").forEach {
                        when {
                            it.startsWith("## ") -> Section(it.drop(3))
                            !it.startsWith("# ") -> Body(it.trim())
                        }
                    }
                }
            }, confirmButton = { TextButton({ dialog = "" }) { Text("Close") } })
    } else if (dialog.isNotEmpty()) {
        val all = dialog == "delete"
        AlertDialog(onDismissRequest = { if (!busy) dialog = "" },
            title = { Text(if (all) "Delete profile and data?" else "Clear scroll history?") },
            text = {
                Column {
                    Body(if (all) "Leave every circle and Global, remove shared results and erase this installation’s data. Winner entries become anonymous. Safety reports may be retained for 90 days. Online deletion may finish in stages. Flick will close."
                    else "Permanently erase local distance records, including unsent totals. Already shared results stay online. New tracking continues if enabled.")
                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            },
            dismissButton = { TextButton({ dialog = "" }, enabled = !busy) { Text("Cancel") } },
            confirmButton = {
                TextButton({
                    busy = true
                    scope.launch {
                        try {
                            if (all) {
                                // Keep credentials until the server acknowledges every removal.
                                app.circle.deleteMemberships()
                                app.global.deleteMembership()
                                check(app.getSystemService(ActivityManager::class.java).clearApplicationUserData())
                            } else {
                                app.stats.clearHistory()
                                message = "Local scroll history cleared."
                            }
                        } catch (e: CancellationException) { throw e }
                        catch (_: Exception) {
                            message = if (all) "Deletion incomplete. Reconnect and retry before uninstalling."
                                else "Could not clear history. Try again."
                        } finally {
                            busy = false
                            dialog = ""
                        }
                    }
                }, enabled = !busy) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            })
    }
}
