package `in`.ashinsabu.flick.ui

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
import `in`.ashinsabu.flick.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.LocalDate

private fun Exception.circleMessage(): String {
    if (this is CancellationException) throw this
    return when ((this as? CircleError)?.reason) {
        "duplicate" -> "You already joined this circle."
        "profile" -> "Choose a different username in Settings."
        "taken" -> "Name taken. Choose another in Settings → Profile."
        "invite" -> "Check the six-digit code."
        "limit" -> "Circle full or too many attempts. Try again later."
        "clock" -> "Check your phone’s date and time."
        "server" -> "Circle unavailable. Check the Supabase setup."
        else -> "Couldn’t connect. Please retry."
    }
}

@Composable
internal fun CirclePage(circle: FriendCircle, today: LocalDate, username: String, focusKey: String = "") {
    if (!circle.configured) {
        Body("This build needs Supabase for circles.")
        return
    }
    val app = androidx.compose.ui.platform.LocalContext.current.applicationContext as FlickApp
    val blocked by app.blocked.collectAsState()
    val joined by circle.joined.collectAsStateWithLifecycle()
    var form by rememberSaveable { mutableStateOf("") }
    var input by rememberSaveable { mutableStateOf("") }
    var latest by rememberSaveable { mutableStateOf(focusKey) }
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
        var agreed by remember(form) { mutableStateOf(false) }
        Panel {
            OutlinedTextField(input, { value ->
                input = if (create) value.take(40) else value.filter { it in '0'..'9' }.take(6)
                error = null
            }, Modifier.fillMaxWidth(), enabled = !busy, singleLine = true,
                label = { Text(if (create) "Circle name" else "6-digit code") },
                keyboardOptions = KeyboardOptions(keyboardType = if (create) KeyboardType.Text else KeyboardType.Number))
            Body("Anyone with the invite code can join. Members can see your username, circle title, join date and completed daily totals via Supabase.")
            CommunityTerms(agreed) { agreed = it }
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
            }, Modifier.fillMaxWidth(), enabled = agreed && !busy && if (create) input.isNotBlank() else input.length == 6) {
                Text(if (create) "Create" else "Join")
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }
    if (joined.isEmpty()) Body("Create a circle to compete with friends each week.")
    val ordered = remember(joined, latest) { joined.sortedByDescending { it.key == latest } }
    ordered.forEach { item ->
        key(item.key) {
            val account = circle.account(item.key)
            ExpandablePanel(if ("title:" + item.key in blocked) "Blocked circle" else item.name, Mark.Friends, open = item.key == latest || item.code.isEmpty()) {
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
    var loading by remember(today) { mutableStateOf(true) }
    var confirm by remember { mutableStateOf(false) }
    var error by remember(today) { mutableStateOf<String?>(null) }
    LaunchedEffect(today, synced, reload) {
        loading = true
        error = null
        try {
            data = loadRanking { account.board() }
        } catch (e: Exception) {
            error = e.circleMessage()
        } finally { loading = false }
    }
    CommunityItem("title:" + item.key, item.name, { account.report(null, it) }) {
        Body("Report or block circle name")
    }
    if (item.code.isNotEmpty()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(item.code, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.primary)
            OutlinedButton({ clipboard.setText(AnnotatedString(item.code)) }) { Text("Copy code") }
        }
    }
    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    LoadingContent(loading && data == null, Modifier.fillMaxWidth()) {
        data?.let { board ->
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Detail("Member", "This week")
                board.members.forEachIndexed { index, friend ->
                    HorizontalDivider()
                    val distance = friend.total?.let(::formatDistance) ?: "—"
                    val label = (index + 1).toString() + ". " + friend.name
                    if (friend.self) Detail(label + " (you)", distance)
                    else CommunityItem(item.key + ":" + friend.name, friend.name, { account.report(friend.name, it) }) {
                        Detail(label, distance)
                    }
                }
            }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        TextButton({ reload++ }, enabled = !loading) { Text(if (error == null) "Refresh" else "Retry") }
        TextButton({ confirm = true }, enabled = !loading) { Text("Leave", color = MaterialTheme.colorScheme.error) }
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false },
        title = { Text("Leave this circle?") },
        text = { Text("Your scores will be deleted. Past wins will show as Former member while the circle exists.") },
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
