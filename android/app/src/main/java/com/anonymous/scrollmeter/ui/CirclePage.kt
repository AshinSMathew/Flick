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
import java.time.format.DateTimeFormatter

@Composable
internal fun CirclePage(circle: FriendCircle, today: LocalDate) {
    if (!circle.configured) {
        Panel {
            Section("Friend Circle is unavailable in this build")
            Body("This build needs a Supabase connection. Your personal tracking still works offline.")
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
    var day by remember(today) { mutableStateOf(today.minusDays(1)) }
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current

    fun request(action: String, date: LocalDate = day) {
        if (busy) return
        busy = true
        message = null
        scope.launch {
            try {
                board = circle.board(action, name, code, date)
                day = if (action == "view") date else today.minusDays(1)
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
                    "server" -> "Friend Circle is unavailable. Check the Supabase setup."
                    else -> "Couldn't reach your circle. Check your connection and try again."
                }
            } finally {
                busy = false
            }
        }
    }
    LaunchedEffect(today) { if (circle.active) request("view") }
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    val data = board
    if (data == null && !circle.active) {
        val valid = name.trim().matches(Regex("[A-Za-z0-9_.-]{2,24}"))
        Panel {
            Section("Compare daily totals with friends")
            Body("No sign-in. Your username and full daily distance are shared with the circle starting on the day you join. App names stay private.")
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
        Body("Totals sync to Supabase at local midnight or when your phone reconnects. Anyone with the code can join. Leave before uninstalling to delete your shared data.")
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
            Body("Anyone with this code can join and see the leaderboard.")
        }
        Panel {
            Section(if (day == today.minusDays(1)) "Yesterday" else "Daily leaderboard")
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton({ request("view", day.minusDays(1)) }, enabled = !busy && day > today.minusDays(7)) { Text("Earlier") }
                Text(day.format(DateTimeFormatter.ofPattern("MMM d")))
                TextButton({ request("view", day.plusDays(1)) }, enabled = !busy && day < today.minusDays(1)) { Text("Later") }
            }
            Body("Shortest distance first. Totals appear after each friend’s local midnight.")
            data.members.forEach { friend ->
                HorizontalDivider()
                Detail(friend.name + if (friend.self) " (you)" else "",
                    friend.total?.let(::formatDistance) ?: "No total yet")
            }
            OutlinedButton({ request("view") }, enabled = !busy) { Text("Refresh") }
        }
        Body("Your ID · " + data.id)
        TextButton({ confirm = true }, enabled = !busy) {
            Text("Leave circle", color = MaterialTheme.colorScheme.error)
        }
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false },
        title = { Text("Leave Friend Circle?") },
        text = { Text("Your name and shared totals will be deleted from this circle. Your phone keeps your tracking history.") },
        confirmButton = { TextButton({ confirm = false; request("leave") }) { Text("Leave") } },
        dismissButton = { TextButton({ confirm = false }) { Text("Cancel") } })
}
