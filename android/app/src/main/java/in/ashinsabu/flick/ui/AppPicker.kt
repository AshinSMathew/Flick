package `in`.ashinsabu.flick.ui

import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal val LocalCatalog = compositionLocalOf<Map<String, String>> { emptyMap() }

@Composable
internal fun rememberCatalog(retry: Int, onError: () -> Unit): Map<String, String>? {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var catalog by remember { mutableStateOf<Map<String, String>?>(null) }
    LifecycleResumeEffect(context, retry) {
        val job = scope.launch {
            try {
                catalog = withContext(Dispatchers.IO) {
                    val pm = context.packageManager
                    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                    pm.queryIntentActivities(intent, 0)
                        .map { it.activityInfo.applicationInfo }
                        .filter { it.enabled && it.packageName != context.packageName &&
                            !`in`.ashinsabu.flick.tracking.sensitiveWindow(it.packageName) }
                        .distinctBy { it.packageName }
                        .map { it.packageName to runCatching { it.loadLabel(pm).toString() }.getOrDefault(it.packageName) }
                        .sortedBy { it.second.lowercase() }.toMap()
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: RuntimeException) {
                if (catalog == null) onError()
            }
        }
        onPauseOrDispose { job.cancel() }
    }
    return catalog
}

@Composable
internal fun AppIcon(id: String) {
    val pm = LocalContext.current.packageManager
    key(id) { AppIconImage(id, pm) }
}

@Composable
private fun AppIconImage(id: String, pm: android.content.pm.PackageManager) {
    val icon by produceState<ImageBitmap?>(null, id, pm) {
        value = withContext(Dispatchers.IO) {
            runCatching { pm.getApplicationIcon(id).toBitmap(96, 96).asImageBitmap() }.getOrNull()
        }
    }
    Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) {
        val bitmap = icon
        if (bitmap == null) Glyph(Mark.Apps) else Image(bitmap, null, Modifier.fillMaxSize())
    }
}

@Composable
internal fun AppSelection(available: Set<String>, selected: Set<String>, save: (Set<String>) -> Unit) {
    val catalog = LocalCatalog.current
    var open by rememberSaveable { mutableStateOf(false) }
    Button(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) { Text("Add apps to track") }
    for (id in available.filter { it in selected }) {
        key(id) {
            Row(Modifier.fillMaxWidth().toggleable(true, role = Role.Switch) { save(selected - id) },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AppIcon(id)
                Text(catalog.getValue(id), Modifier.weight(1f))
                Switch(true, onCheckedChange = null)
            }
        }
    }
    if (!open) return
    var query by rememberSaveable { mutableStateOf("") }
    var draft by rememberSaveable { mutableStateOf<List<String>>(ArrayList(selected)) }
    val matches = remember(query, catalog) {
        catalog.keys.filter { catalog.getValue(it).contains(query.trim(), true) || it.contains(query.trim(), true) }
    }
    Dialog(onDismissRequest = { open = false },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        BoxWithConstraints(
            Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(horizontal = 12.dp, vertical = 20.dp),
            contentAlignment = Alignment.Center,
        ) {
            val showTitle = maxHeight >= 360.dp
            Surface(Modifier.widthIn(max = 560.dp).fillMaxWidth().fillMaxHeight(0.94f),
                shape = MaterialTheme.shapes.large) {
                Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (showTitle) Text("Choose apps to track", style = meterType.titleLarge)
                    OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(),
                        label = { Text("Search installed apps") }, singleLine = true)
                    LazyColumn(Modifier.weight(1f)) {
                        if (matches.isEmpty()) item { Body(if (catalog.isEmpty()) "No apps available." else "No matching apps.") }
                        items(matches, key = { it }) { id ->
                            val checked = id in draft
                            Row(Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox) {
                                draft = ArrayList(if (it) draft + id else draft - id)
                            }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                AppIcon(id)
                                Column(Modifier.weight(1f)) {
                                    Text(catalog.getValue(id))
                                    Text(id, style = meterType.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Checkbox(checked, onCheckedChange = null)
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { open = false }) { Text("Cancel") }
                        Button(modifier = Modifier.weight(1f).heightIn(min = 52.dp), enabled = available.isNotEmpty(), onClick = {
                            save(draft.intersect(available))
                            open = false
                        }) { Text("Save (${draft.size})") }
                    }
                }
            }
        }
    }
}
