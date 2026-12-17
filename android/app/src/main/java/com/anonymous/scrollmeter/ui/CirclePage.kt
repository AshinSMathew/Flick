package com.anonymous.scrollmeter.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.anonymous.scrollmeter.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.LocalDate
import android.Manifest
import android.os.Build
import android.app.NotificationManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
internal fun CirclePage(circle: FriendCircle, today: LocalDate) {
    if (!circle.configured) {
        Panel {
            Section("Circle unavailable")
            Body("This build needs Supabase.")
        }
        return
    }
    var name by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf("") }
    var joining by rememberSaveable { mutableStateOf(false) }
    var board by remember(today) { mutableStateOf<Board?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var confirm by remember { mutableStateOf(false) }
    val synced by circle.synced.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) circle.checkWinner()
    }
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current

    fun request(action: String) {
        if (busy) return
        busy = true
        message = null
        scope.launch {
            try {
                board = circle.board(action, name, code)
                joining = false
                code = ""
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!circle.active) board = null
                message = when ((e as? CircleError)?.reason) {
                    "missing" -> "Your circle membership has ended."
                    "taken" -> "That username is taken in this circle."
                    "invite" -> "Circle not found. Check the six digits."
                    "limit" -> "Too many attempts. Try again in an hour."
                    "clock" -> "Check the date and time on your phone."
                    "server" -> "Check your Supabase setup."
                    else -> "Check your connection and retry."
                }
            } finally {
                busy = false
            }
        }
    }
    LaunchedEffect(today, synced) { if (circle.active) request("view") }
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    val data = board
    if (data == null && !circle.active) {
        val valid = name.trim().matches(Regex("[A-Za-z0-9_.-]{2,24}"))
        Panel {
            Section("Who scrolls the most?")
            Body("Share your name and distance with your circle. Apps stay private.")
            OutlinedTextField(name, { name = it.take(24) }, Modifier.fillMaxWidth(),
                label = { Text("Username") }, singleLine = true, enabled = !busy,
                supportingText = { Text("2–24 letters (A–Z), numbers, dots, dashes or underscores") })
            if (joining) {
                OutlinedTextField(code, { code = it.filter { c -> c in '0'..'9' }.take(6) },
                    Modifier.fillMaxWidth(), singleLine = true, enabled = !busy,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    label = { Text("6-digit circle code") })
                Button({ request("join") }, Modifier.fillMaxWidth(), enabled = !busy && valid && code.length == 6) {
                    Text("Join Friend Circle")
                }
                TextButton({ joining = false; message = null }, enabled = !busy) { Text("Back") }
            } else {
                Button({ request("create") }, Modifier.fillMaxWidth(), enabled = !busy && valid) {
                    Text("Create Friend Circle")
                }
                OutlinedButton({ joining = true; message = null }, Modifier.fillMaxWidth(), enabled = !busy) {
                    Text("Join Friend Circle")
                }
            }
        }
        Body("Daily totals sync after midnight.")
    } else if (data == null) {
        if (!busy) Button({ request("view") }) { Text("Reload circle") }
    } else {
        Panel {
            Section("Invite friends")
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween) {
                Text(data.code, style = MaterialTheme.typography.headlineLarge,
                    letterSpacing = 3.sp, color = MaterialTheme.colorScheme.primary)
                OutlinedButton({ clipboard.setText(AnnotatedString(data.code)) }) { Text("Copy code") }
            }
            Body("Share this code and see whose thumb goes the distance.")
        }
        Panel {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("This week", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                TextButton({ request("view") }, enabled = !busy) { Text("Refresh") }
            }
            data.members.forEachIndexed { index, friend ->
                HorizontalDivider()
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text((index + 1).toString(), Modifier.widthIn(min = 32.dp),
                        color = MaterialTheme.colorScheme.primary)
                    Text(friend.name + if (friend.self) " (you)" else "", Modifier.weight(1f))
                    Text(friend.total?.let(::formatDistance) ?: "—", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        LaunchedEffect(data.code) {
            if (Build.VERSION.SDK_INT >= 33 && !context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()) {
                if (circle.askForAlerts()) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        TextButton({ confirm = true }, enabled = !busy) {
            Text("Leave circle", color = MaterialTheme.colorScheme.error)
        }
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false },
        title = { Text("Leave Friend Circle?") },
        text = { Text("Delete your shared totals? Your local history stays.") },
        confirmButton = { TextButton({ confirm = false; request("leave") }) { Text("Leave") } },
        dismissButton = { TextButton({ confirm = false }) { Text("Cancel") } })
}
