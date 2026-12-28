package `in`.ashinsabu.flick.ui

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import `in`.ashinsabu.flick.FlickApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

// Bound the entire ranking read, including any wait for an in-flight sync.
internal suspend fun <T : Any> loadRanking(fetch: suspend () -> T): T =
    kotlinx.coroutines.withTimeoutOrNull(35_000) { fetch() }
        ?: throw java.io.IOException("Ranking request timed out")

@Composable
internal fun CommunityTerms(agreed: Boolean, compact: Boolean = false, accept: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(agreed, accept)
        Text("I agree to the community rules", Modifier.clickable { accept(!agreed) })
    }
    val rules = "No abuse, hate, sexual content, threats, spam, impersonation or private details. Violations can lead to removal. Tap a name to report or block it."
    if (compact) {
        var open by remember { mutableStateOf(false) }
        TextButton({ open = true }) { Text("View rules") }
        if (open) AlertDialog(onDismissRequest = { open = false }, title = { Text("Community rules") },
            text = { Body(rules) }, confirmButton = { TextButton({ open = false }) { Text("Close") } })
    } else Body(rules)
}

@Composable
internal fun CommunityItem(key: String, label: String, report: suspend (String) -> Unit,
                           content: @Composable () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as? FlickApp
    if (app == null || key.isBlank()) {
        content()
        return
    }
    val blocked by app.blocked.collectAsState()
    val scope = rememberCoroutineScope()
    var open by remember(key) { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val hidden = key in blocked
    Box(Modifier.fillMaxWidth().heightIn(min = 48.dp)
        .clickable(onClickLabel = "Report or block") { open = true }, contentAlignment = Alignment.CenterStart) {
        if (hidden) Body("Blocked • Tap to manage") else content()
    }
    if (open) AlertDialog(onDismissRequest = { if (!busy) open = false },
        title = { Text(if (hidden) "Blocked" else label) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Body("Report content or a user to Flick for review. Blocking hides this entry on this phone.")
                listOf("Abuse", "Impersonation", "Spam", "Other").forEach { reason ->
                    TextButton(enabled = !busy, onClick = {
                        busy = true
                        scope.launch {
                            try {
                                report(reason)
                                Toast.makeText(context, "Report sent for review", Toast.LENGTH_SHORT).show()
                                open = false
                            } catch (e: CancellationException) { throw e }
                            catch (_: Exception) {
                                Toast.makeText(context, "Report failed. Retry or email ashinsabu005@gmail.com", Toast.LENGTH_LONG).show()
                            } finally { busy = false }
                        }
                    }) { Text("Report • $reason") }
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        dismissButton = { TextButton({ open = false }, enabled = !busy) { Text("Cancel") } },
        confirmButton = {
            TextButton({
                app.setBlocked(key, !hidden)
                open = false
            }, enabled = !busy) { Text(if (hidden) "Unblock" else "Block") }
        })
}

@Composable
internal fun GlobalItem(reference: String, name: String, week: java.time.LocalDate? = null,
                        content: @Composable () -> Unit) {
    val app = LocalContext.current.applicationContext as? FlickApp
    if (app == null) content()
    else CommunityItem(reference, name, { reason -> app.global.report(reference, reason, week) }, content)
}
