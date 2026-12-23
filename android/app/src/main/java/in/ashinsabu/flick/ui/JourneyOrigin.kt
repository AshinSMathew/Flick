package `in`.ashinsabu.flick.ui

import android.Manifest
import `in`.ashinsabu.flick.FlickApp
import android.os.Build
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.CancellationSignal
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import `in`.ashinsabu.flick.data.Preferences
import `in`.ashinsabu.flick.journey.*
import kotlinx.coroutines.*
import kotlin.coroutines.resume

private const val permission = Manifest.permission.ACCESS_COARSE_LOCATION

internal fun canLocate(context: Context) =
    ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

// Only the nearest catalogue city is returned. No geocoder or coordinates leave the device.
private suspend fun nearbyCity(context: Context, cities: List<City>): City? {
    val manager = context.getSystemService(LocationManager::class.java) ?: return null
    val point = try {
        if (!canLocate(context) || !manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) return null
        withTimeoutOrNull(9000) {
            suspendCancellableCoroutine<Point?> { result ->
                val cancel = CancellationSignal()
                result.invokeOnCancellation { cancel.cancel() }
                LocationManagerCompat.getCurrentLocation(manager, LocationManager.NETWORK_PROVIDER,
                    cancel, ContextCompat.getMainExecutor(context)) { location ->
                    if (result.isActive) result.resume(location?.let { Point(it.latitude, it.longitude) })
                }
            }
        }
    } catch (_: SecurityException) { null }
      catch (_: IllegalArgumentException) { null } ?: return null
    return withContext(Dispatchers.Default) {
        cities.minByOrNull { it.at.angle(point) }?.takeIf { it.at.distance(point) <= 150*KM }
    }
}

@Composable
internal fun JourneyOrigin(saved: String, prefs: Preferences, compact: Boolean = false) {
    val origin = remember(saved) { if (saved.isEmpty()) null else Route.origin(saved) }
    var open by rememberSaveable { mutableStateOf(false) }
    val app = LocalContext.current.applicationContext as FlickApp
    val permissionRequest = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val destination = remember(saved) {
        if ("\n#trip1\n" in saved) Route.origin(saved.substringAfter('\n')) else null
    }
    if (!compact && origin != null) Body(origin.name + (destination?.let { " → " + it.name } ?: ""))
    OutlinedButton(onClick = { open = true }) {
        Text(when {
            destination != null -> "New journey"
            origin != null -> "Choose destination"
            else -> "Plan journey"
        })
    }
    if (open) CityPicker(origin, destination != null, { open = false }) { route ->
        app.stats.flush()
        val baseline = app.stats.lifetime.value
        if (baseline == null || app.stats.error.value) false else {
            if (prefs.saveJourney(route.encode(from = baseline))) {
                open = false
                if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(app,
                        Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    permissionRequest.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                true
            } else false
        }
    }
}

@Composable
private fun CityPicker(origin: City?, replacing: Boolean, close: () -> Unit, save: suspend (Route) -> Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var start by remember { mutableStateOf(origin) }
    var end by remember { mutableStateOf<City?>(null) }
    var editingStart by remember { mutableStateOf(origin == null) }
    var query by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var locating by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    var locatingJob by remember { mutableStateOf<Job?>(null) }
    fun select(city: City) {
        if (editingStart) {
            start = city
            editingStart = false
            end = null
        } else if (city.at == start?.at) {
            notice = "Choose a different destination."
            return
        } else end = city
        notice = ""
        query = ""
    }
    val catalog by produceState<List<Pair<City,String>>?>(null) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                context.assets.open("journey/cities.tsv").bufferedReader().useLines { lines ->
                    lines.map { City.parse(it) }.map { it to it.label.searchKey() }.toList()
                }
            }.getOrDefault(emptyList())
        }
    }
    val matches by produceState(emptyList<City>(), query, catalog) {
        val key = query.trim().searchKey()
        val all = catalog.orEmpty()
        value = withContext(Dispatchers.Default) {
            all.asSequence().filter { key in it.second }.sortedBy { it.second.indexOf(key) }
                .take(60).map { it.first }.toList()
        }
    }
    fun locate() {
        locatingJob = scope.launch {
            locating = true
            notice = ""
            val city = nearbyCity(context, catalog.orEmpty().map { it.first })
            locating = false
            if (city != null) select(city) else notice = "No nearby city found. Search by name."
        }
    }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it && editingStart) locate() else if (!it) notice = "Location off. Search by name."
    }
    val from = start
    val to = end
    val route by produceState<Route?>(null,from,to) {
        value = null
        if (from != null && to != null) value = withContext(Dispatchers.Default) {
            Route.plan(from,to,if (from.country == to.country) loadLines(context,from.country) else emptyList())
        }
    }
    val preview = route?.takeIf { it.start == from && it.end == to }
    AlertDialog(onDismissRequest = { if (!busy) close() },
        title = { Text(when {
            editingStart -> "Starting city"
            to == null -> "Destination"
            else -> "Your journey"
        }) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!editingStart && from != null) {
                    Text("From · " + from.label)
                    if (to == null) TextButton(onClick = {
                        editingStart = true
                        query = ""
                        notice = ""
                    }) { Text("Change start") }
                }
                if (to != null) {
                    Text("To · " + to.label)
                    if (preview == null) LinearProgressIndicator() else {
                        Text(journeyDistance(preview.length), style = meterType.headlineSmall)
                        Body(if (preview.byRoad) "Estimated road route" else "Direct distance · No connected road route available")
                        Body(if (replacing) "This replaces your trip. Your lifetime total stays the same."
                            else "Only new scrolling counts. Allow notifications for an arrival alert.")
                    }
                } else {
                    if (editingStart) {
                        Body("Use approximate location once to suggest a city, or search offline.")
                        TextButton(enabled = !catalog.isNullOrEmpty() && !locating, onClick = {
                            if (canLocate(context)) locate() else request.launch(permission)
                        }) { Text(if (locating) "Finding city…" else "Use approximate location") }
                    }
                    OutlinedTextField(query, {
                        locatingJob?.cancel()
                        locating = false
                        notice = ""
                        query = it
                    }, label = { Text("Search city or country") }, singleLine = true)
                    when {
                        catalog == null -> LinearProgressIndicator()
                        catalog.isNullOrEmpty() -> Body("The city list is unavailable.")
                        matches.isEmpty() -> Body("Try a nearby city.")
                        else -> LazyColumn(Modifier.heightIn(max = 220.dp)) {
                            items(matches) { item ->
                                Text(item.label, Modifier.fillMaxWidth().clickable {
                                    locatingJob?.cancel()
                                    locating = false
                                    select(item)
                                }.heightIn(min = 48.dp).padding(vertical = 12.dp))
                            }
                        }
                    }
                }
                if (notice.isNotEmpty()) Body(notice)
            }
        }, confirmButton = {
            if (preview != null) TextButton(enabled = !busy, onClick = {
                busy = true
                scope.launch {
                    if (!save(preview)) {
                        busy = false
                        notice = "Couldn’t save the trip. Try again."
                    }
                }
            }) { Text(if (busy) "Starting…" else "Start journey") }
        }, dismissButton = {
            TextButton(enabled = !busy, onClick = { if (to == null) close() else end = null }) {
                Text(if (to == null) "Cancel" else "Back")
            }
        })
}
