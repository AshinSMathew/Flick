package `in`.ashinsabu.flick.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.window.Dialog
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
        "profile" -> "Check your name and country."
        "missing" -> "Membership not found. Leave and join again."
        else -> "Global Leaderboard is unavailable. Please retry."
    }
}

@Composable
internal fun CountryDropdown(code: String, select: (String) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val selected = country(code)
    OutlinedButton({ expanded = true }, Modifier.fillMaxWidth().heightIn(min = 54.dp),
        shape = MaterialTheme.shapes.small) {
        Text(selected?.let { it.flag + "  " + it.name } ?: "Country (optional)", Modifier.weight(1f))
        Glyph(Mark.Arrow, modifier = Modifier.size(18.dp).rotate(90f))
    }
    if (expanded) Dialog(onDismissRequest = { expanded = false }) {
        var query by rememberSaveable { mutableStateOf("") }
        val results = remember(query) { countriesMatching(query) }
        Surface(shape = MaterialTheme.shapes.large) {
            Column(Modifier.fillMaxWidth().fillMaxHeight(.82f).padding(16.dp)) {
                Section("Choose country")
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text("Search country or code") })
                if (results.isEmpty()) Body("No countries found")
                key(query) {
                    LazyColumn(Modifier.weight(1f)) {
                        items(results, key = { it.code }) { entry ->
                            val active = entry.code == code
                            Surface(color = if (active) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.small) {
                                Row(Modifier.fillMaxWidth().heightIn(min = 52.dp)
                                    .selectable(active, role = Role.RadioButton) {
                                        select(entry.code)
                                        expanded = false
                                    }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(entry.flag)
                                    Text(entry.name, Modifier.weight(1f).padding(horizontal = 10.dp))
                                    if (active) Glyph(Mark.Check, MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }
                TextButton({ expanded = false }, Modifier.align(Alignment.End)) { Text("Cancel") }
            }
        }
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
            country(code)?.let { Body(it.flag + "  " + it.name) } ?: Body("Choose a country in Settings → Profile to join.")
            Body("Your username, country, weekly distance and rank will be public.")
            Body("Daily totals go to Supabase. Winners appear in the Hall of Fame. Enable notifications in Android settings for your final rank.")
            CommunityTerms(agreed) { agreed = it }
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
