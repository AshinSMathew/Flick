package `in`.ashinsabu.flick.ui

import androidx.compose.foundation.layout.*
import androidx.compose.ui.Alignment
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import `in`.ashinsabu.flick.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.io.IOException

internal fun Exception.globalMessage(): String {
    if (this is CancellationException) throw this
    if (this is IOException) return "Offline. Check your connection and retry."
    return when ((this as? CircleError)?.reason) {
        "limit" -> "Too many requests. Try again in a minute."
        "clock" -> "Check the date and time on your phone."
        "profile" -> "Check your name and location."
        "missing" -> "Membership not found. Leave and join again."
        else -> "Global Leaderboard is unavailable. Please retry."
    }
}


@Composable
internal fun GlobalForm(board: GlobalBoard, username: String, code: String, hall: () -> Unit, joined: () -> Unit) {
    val scope = rememberCoroutineScope()
    var agreed by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Global Leaderboard", style = MaterialTheme.typography.headlineSmall)
        Panel {
            Section(username)
            country(code)?.let { Body(it.flag + "  " + it.name) } ?: Body("Choose a location in Settings to join.")
            Body("Your name, country, weekly distance and rank will be public. Only your country is shown on the leaderboard.")
            CommunityTerms(agreed, compact = true) { agreed = it }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            Button({
                busy = true
                error = null
                scope.launch {
                    try {
                        board.join(username, code)
                        joined()
                    } catch (e: Exception) { error = e.globalMessage() }
                    finally { busy = false }
                }
            }, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !busy && agreed && code.isNotEmpty()) {
                Text("Join Global Leaderboard")
            }
            OutlinedButton(hall, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Hall of Fame") }
        }
    }
}

@Composable
internal fun LeaveConfirmation(dismiss: () -> Unit, leave: () -> Unit) {
    AlertDialog(onDismissRequest = dismiss,
        title = { Text("Leave Global Leaderboard?") },
        text = { Text("Your global results will be removed when connected. Your circles and local history stay.") },
        confirmButton = { TextButton(leave) { Text("Leave") } },
        dismissButton = { TextButton(dismiss) { Text("Cancel") } })
}
