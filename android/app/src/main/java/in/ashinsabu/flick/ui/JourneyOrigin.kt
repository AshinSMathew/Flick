package `in`.ashinsabu.flick.ui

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
import `in`.ashinsabu.flick.FlickApp
import `in`.ashinsabu.flick.journey.*
import kotlinx.coroutines.*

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
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(expanded,term,index,retry) {
        loading = false
        failed = false
        if (!searching) {
            ready = ""
            delay(130)
            results = null
            return@LaunchedEffect
        }
        results = null
        ready = ""
        delay(450)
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
        } catch (_: RuntimeException) {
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
                placeholder = { Text("Search cities", style = meterType.bodySmall,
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
                    Text(label, style = if (selected == null) meterType.titleMedium else meterType.labelMedium,
                        color = if (selected == null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                    if (selected != null) Text(selected.label, style = meterType.bodyMedium,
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
                    failed -> Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Check your connection.", Modifier.weight(1f))
                        TextButton({ retry++ }) { Text("Retry") }
                    }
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
                                    val subtitle = remember(city) {
                                        listOf(city.region, city.country)
                                            .filter { it.isNotBlank() && it != city.name }
                                            .distinct().joinToString(", ").ifBlank { city.country }
                                    }
                                    Text(subtitle, style = meterType.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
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

@Composable
internal fun StartingCityPicker(index: PlaceIndex, city: City?, save: suspend (City) -> Boolean) {
    val scope = rememberCoroutineScope()
    var expanded by rememberSaveable { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    PlaceField("Your location", city, index, expanded, !saving,
        { expanded = true; failed = false }, { expanded = false }) { place ->
        if (place.at != city?.at) {
            saving = true
            scope.launch {
                try { failed = !save(place) }
                finally { saving = false }
            }
        }
    }
    if (failed) Body("Couldn’t save the city. Try again.")
}

@Composable
internal fun JourneyOrigin(config: `in`.ashinsabu.flick.data.Settings) {
    val app = LocalContext.current.applicationContext as FlickApp
    val raw = config.journeyRoute
    val city = remember(raw) { Route.origin(raw) }
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf<City?>(null) }
    var resolving by remember { mutableStateOf(false) }
    var resolveFailed by remember { mutableStateOf(false) }
    var showConflict by remember(config.locationConflict) { mutableStateOf(config.locationConflict) }
    if (showConflict && config.locationConflict && city != null) {
        AlertDialog(onDismissRequest = { showConflict = false },
            title = { Text("Confirm your location") },
            text = { Body("Your saved country differs from your journey location. Use ${city.label} for both?") },
            confirmButton = { TextButton(onClick = {
                resolving = true
                scope.launch {
                    resolveFailed = !app.preferences.useJourneyLocationCountry(raw)
                    resolving = false
                }
            }, enabled = !resolving) { Text(if (resolving) "Saving…" else "Use this location") } },
            dismissButton = { TextButton(onClick = { showConflict = false }) { Text("Decide later") } })
    }
    if (resolveFailed) Body("Couldn’t save the location. Try again.")
    StartingCityPicker(app.places, city) {
        if (city == null) app.preferences.saveJourney(it.encode(), expected=raw)
        else { pending = it; true }
    }
    pending?.let { place ->
        AlertDialog(onDismissRequest = { pending = null },
            title = { Text("Start in ${place.name}?") },
            text = { Body("Your journey will restart here using your lifetime distance. Your scrolling statistics stay the same.") },
            confirmButton = { TextButton({
                pending = null
                scope.launch {
                    if (!app.preferences.saveJourney(place.encode(),expected=raw))
                        message = "Couldn’t change the starting place. Try again."
                }
            }) { Text("Change location") } },
            dismissButton = { TextButton({ pending=null }) { Text("Cancel") } })
    }
    if (message.isNotBlank()) Body(message)
}
