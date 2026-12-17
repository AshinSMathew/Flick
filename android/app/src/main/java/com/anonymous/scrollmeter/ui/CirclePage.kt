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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anonymous.scrollmeter.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.LocalDate

private fun Exception.circleMessage(): String {
    if (this is CancellationException) throw this
    return when ((this as? CircleError)?.reason) {
        "duplicate" -> "You already joined this circle."
        "taken" -> "Name taken. Choose another in Settings → Profile."
        "invite" -> "Check the six-digit code."
        "limit" -> "Circle full or too many attempts. Try again later."
        "clock" -> "Check your phone’s date and time."
        "server" -> "Circle unavailable. Check the Supabase setup."
        else -> "Couldn’t connect. Please retry."
    }
}

@Composable
internal fun CirclePage(circle: FriendCircle, today: LocalDate, username: String) {
    if (!circle.configured) {
        Body("This build needs Supabase for circles.")
        return
    }
    val joined by circle.joined.collectAsStateWithLifecycle()
    var form by rememberSaveable { mutableStateOf("") }
    var input by rememberSaveable { mutableStateOf("") }
    var latest by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    fun toggle(action: String) {
        form = if (form == action) "" else action
        error = null
        input = ""
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Button({ toggle("create") }, Modifier.weight(1f), enabled = !busy,
            contentPadding = PaddingValues(8.dp)) { Text("Create a circle") }
        OutlinedButton({ toggle("join") }, Modifier.weight(1f), enabled = !busy,
            contentPadding = PaddingValues(8.dp)) { Text("Join a circle") }
    }
    if (form.isNotEmpty()) {
        val create = form == "create"
        Panel {
            OutlinedTextField(input, { value ->
                input = if (create) value.take(40) else value.filter { it in '0'..'9' }.take(6)
                error = null
            }, Modifier.fillMaxWidth(), enabled = !busy, singleLine = true,
                label = { Text(if (create) "Circle name" else "6-digit code") },
                keyboardOptions = KeyboardOptions(keyboardType = if (create) KeyboardType.Text else KeyboardType.Number))
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Button({
                busy = true
                scope.launch {
                    try {
                        latest = circle.enroll(create, username, input.trim())
                        toggle(form)
                    } catch (e: Exception) {
                        error = e.circleMessage()
                    } finally { busy = false }
                }
            }, Modifier.fillMaxWidth(), enabled = !busy && if (create) input.isNotBlank() else input.length == 6) {
                Text(if (create) "Create" else "Join")
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }
    if (joined.isEmpty()) Body("Circles share your name and daily distance after midnight.")
    joined.sortedByDescending { it.key == latest }.forEach { item ->
        key(item.key) {
            val account = circle.account(item.key)
            ExpandablePanel(item.name, Mark.Friends, open = item.key == latest || item.code.isEmpty()) {
                CircleDetails(circle, account, item, today)
            }
        }
    }
}

@Composable
private fun CircleDetails(circle: FriendCircle, account: CircleAccount, item: JoinedCircle, today: LocalDate) {
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val synced by account.synced.collectAsStateWithLifecycle()
    var data by remember(today) { mutableStateOf<Board?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var confirm by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(today, synced, reload) {
        loading = true
        error = null
        try {
            data = account.board()
        } catch (e: Exception) {
            error = e.circleMessage()
        } finally { loading = false }
    }
    if (item.code.isNotEmpty()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(item.code, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.primary)
            OutlinedButton({ clipboard.setText(AnnotatedString(item.code)) }) { Text("Copy code") }
        }
    }
    if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    data?.let { board ->
        Detail("Member", "This week")
        board.members.forEachIndexed { index, friend ->
            HorizontalDivider()
            Detail("${index + 1}. ${friend.name}" + if (friend.self) " (you)" else "",
                friend.total?.let(::formatDistance) ?: "—")
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        TextButton({ reload++ }, enabled = !loading) { Text("Refresh") }
        TextButton({ confirm = true }, enabled = !loading) { Text("Leave", color = MaterialTheme.colorScheme.error) }
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false },
        title = { Text("Leave ${item.name}?") },
        text = { Text("Only your totals in this circle will be deleted.") },
        confirmButton = {
            TextButton({
                confirm = false
                loading = true
                scope.launch {
                    try { circle.leave(item.key) }
                    catch (e: Exception) { error = e.circleMessage() }
                    finally { loading = false }
                }
            }) { Text("Leave") }
        },
        dismissButton = { TextButton({ confirm = false }) { Text("Cancel") } })
}
