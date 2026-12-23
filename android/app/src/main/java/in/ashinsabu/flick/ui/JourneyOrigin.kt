package `in`.ashinsabu.flick.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.draw.alpha
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.activity.compose.BackHandler
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import `in`.ashinsabu.flick.FlickApp
import `in`.ashinsabu.flick.journey.*
import kotlinx.coroutines.*

@Composable
internal fun JourneyPlanner(origin: City?, replacing: Boolean, close: () -> Unit) {
    val app = LocalContext.current.applicationContext as FlickApp
    val prefs = app.preferences
    val scope = rememberCoroutineScope()
    var start by rememberSaveable { mutableStateOf(origin?.encode()) }
    var end by rememberSaveable { mutableStateOf<String?>(null) }
    var active by remember { mutableIntStateOf(-1) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    val from = remember(start) { start?.let(City::parse) }
    val to = remember(end) { end?.let(City::parse) }
    val same = from != null && to != null && (from.at == to.at || from.label == to.label)
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val index = app.places
    val previewMap by produceState<Atlas?>(null, from, to) {
        value = null
        if (from != null && to != null && !same) value = withContext(Dispatchers.Default) {
            val lines = setOf(from.country,to.country).flatMap { loadLines(app,it) }
            val route = Route.plan(from,to,lines)
            Atlas(lines,listOf(from,to),route)
        }
    }
    val preview = previewMap?.route?.takeIf { it.start == from && it.end == to }
    PlaceField("From", from, index, active == 0, !saving, { active = 0 }, { active = -1 }) {
        start = it.encode()
        active = -1
    }
    PlaceField("To", to, index, active == 1, !saving, { active = 1 }, { active = -1 }) {
        end = it.encode()
        active = -1
    }
    when {
        same -> Body("Choose a different destination.")
        preview != null -> Body(journeyDistance(preview.length) +
            if (preview.byRoad) " · Estimated route" else " · Direct distance")
        from != null && to != null -> LinearProgressIndicator(Modifier.fillMaxWidth())
    }
    if (preview != null && active < 0) {
        val atlas = previewMap
        if (atlas != null) key(preview) {
            Box(Modifier.fillMaxWidth().height(178.dp)) {
                JourneyMap(atlas, preview.progress(0), preview.start.name)
            }
        }
    }
    if (error) Body("Couldn’t save your journey. Try again.")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(enabled = preview != null && !saving && active < 0, onClick = {
            if (preview == null) return@Button
            saving = true
            error = false
            scope.launch {
                app.stats.flush()
                val baseline = app.stats.lifetime.value
                if (baseline == null || app.stats.error.value ||
                    !prefs.saveJourney(preview.encode(from = baseline))) {
                    error = true
                    saving = false
                    return@launch
                }
                if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(app,
                    Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    request.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                close()
            }
        }) { Text(if (saving) "Starting…" else if (replacing) "Replace journey" else "Start journey") }
        if (replacing) TextButton(onClick = close, enabled = !saving) { Text("Cancel") }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun PlaceField(label: String, selected: City?, index: PlaceIndex, expanded: Boolean,
                        enabled: Boolean, focus: () -> Unit, collapse: () -> Unit, select: (City) -> Unit) {
    val manager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<City>?>(null) }
    var loading by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var ready by remember { mutableStateOf("") }
    val term = query.trim()
    val searching = expanded && term.searchKey().length >= 2
    val bring = remember { BringIntoViewRequester() }
    val height = (LocalConfiguration.current.screenHeightDp * .27f).coerceIn(112f,212f).dp
    fun dismiss() {
        manager.clearFocus()
        keyboard?.hide()
        query = ""
        collapse()
    }
    val requester = remember { FocusRequester() }
    BackHandler(enabled = expanded) { dismiss() }
    LaunchedEffect(expanded) {
        if (expanded) requester.requestFocus() else query = ""
    }
    LaunchedEffect(expanded,term,index) {
        loading = false
        failed = false
        if (!searching) {
            ready = ""
            delay(130)
            results = null
            return@LaunchedEffect
        }
        delay(150)
        val skeleton = launch {
            delay(180)
            if (results == null) loading = true
        }
        try {
            results = index.search(term)
        } catch (e: CancellationException) {
            throw e
        } catch (_: java.io.IOException) {
            failed = true
            results = emptyList()
        } catch (_: android.database.SQLException) {
            failed = true
            results = emptyList()
        } finally {
            skeleton.cancel()
            loading = false
        }
        ready = term
    }
    val show = searching && (results != null || loading)
    LaunchedEffect(show) {
        if (show) {
            delay(190)
            bring.bringIntoView()
        }
    }
    Column(Modifier.fillMaxWidth().bringIntoViewRequester(bring)) {
        val field = Modifier.fillMaxWidth().testTag("journey-" + label)
        if (expanded) {
            OutlinedTextField(
                value = query, onValueChange = { query = it.take(90) },
                label = { Text(label) },
                placeholder = { Text("Search city, place or country", style = meterType.bodySmall,
                    maxLines = 2, overflow = TextOverflow.Ellipsis) },
                trailingIcon = {
                    TextButton(onClick = { if (query.isEmpty()) dismiss() else query = "" }) {
                        Text(if (query.isEmpty()) "Close" else "Clear")
                    }
                },
                modifier = field.focusRequester(requester),
                enabled = enabled, singleLine = true
            )
        } else {
            OutlinedButton(onClick = focus, enabled = enabled, modifier = field.heightIn(min = 60.dp),
                shape = MaterialTheme.shapes.medium, contentPadding = PaddingValues(14.dp,8.dp)) {
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.Start) {
                    Text(label, style = meterType.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(selected?.label ?: "Choose a place", style = meterType.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface)
                }
                Text("⌄", style = meterType.titleMedium)
            }
        }
        AnimatedVisibility(show, enter = expandVertically(tween(170)) + fadeIn(tween(130)),
            exit = shrinkVertically(tween(120)) + fadeOut(tween(90))) {
            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceVariant) {
                val rows = results.orEmpty()
                when {
                    loading -> SearchSkeleton()
                    failed -> Box(Modifier.padding(16.dp)) { Body("Place search unavailable. Try again.") }
                    rows.isEmpty() -> Box(Modifier.padding(16.dp)) { Body("No matching places found") }
                    else -> {
                        val alpha by animateFloatAsState(if (ready == term) 1f else .55f,
                            animationSpec = tween(130), label = "Suggestions")
                        val scroll = rememberLazyListState()
                        LaunchedEffect(ready) { scroll.scrollToItem(0) }
                        LazyColumn(Modifier.fillMaxWidth().heightIn(max = height)
                            .alpha(alpha).animateContentSize(tween(150)), state = scroll) {
                            items(rows) { city ->
                                Column(Modifier.fillMaxWidth().clickable(enabled = ready == term) {
                                    dismiss()
                                    select(city)
                                }.padding(horizontal = 15.dp, vertical = 9.dp)) {
                                    Text(city.name, style = meterType.titleMedium)
                                    Text(listOf(city.region, city.country).filter { it.isNotBlank() && it != city.name }
                                        .distinct().joinToString(", ").ifBlank { city.country },
                                        style = meterType.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchSkeleton() {
    val transition = rememberInfiniteTransition(label = "Finding places")
    val opacity by transition.animateFloat(.08f,.2f,
        infiniteRepeatable(tween(600), RepeatMode.Reverse), label = "Place pulse")
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        repeat(3) { i ->
            Box(Modifier.fillMaxWidth(.65f-i*.1f).height(12.dp)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = opacity), MaterialTheme.shapes.small))
        }
    }
}
