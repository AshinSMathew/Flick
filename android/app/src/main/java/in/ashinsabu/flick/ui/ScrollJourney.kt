package `in`.ashinsabu.flick.ui

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.ashinsabu.flick.FlickApp
import `in`.ashinsabu.flick.formatDistance
import `in`.ashinsabu.flick.journey.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

internal fun loadLines(context: Context, country: String) = try {
    readRegion(context.assets.open("journey/regions.bin"), country)
} catch (_: IOException) {
    emptyList<MapLine>()
}

internal class Atlas(val lines: List<MapLine>, val cities: List<City>, val route: Route)

@Composable
internal fun ScrollJourney(encoded: String) {
    val app = LocalContext.current.applicationContext as FlickApp
    val total by app.stats.lifetime.collectAsStateWithLifecycle()
    val origin = remember(encoded) { Route.origin(encoded) }
    Panel {
        Section("Scroll Journey")
        val distance = total ?: return@Panel
        val hasTrip = remember(encoded) { "\n#trip1\n" in encoded }
        if (origin == null || !hasTrip) {
            Body(if (origin == null) "Choose two cities to see how far your scrolling takes you."
                else "Starting in " + origin.label)
        } else key(encoded) {
            var failed by remember { mutableStateOf(false) }
            val atlas by produceState<Atlas?>(null) {
                value = withContext(Dispatchers.IO) {
                    val route = Route.decode(encoded) ?: return@withContext null
                    val countries = setOf(origin.country,route.end.country)
                    val lines = countries.flatMap { loadLines(app,it) }
                    val cities = try {
                        app.assets.open("journey/cities.tsv").bufferedReader().useLines { rows ->
                            rows.filter { it.substringAfter('\t').substringBefore('\t') in countries }
                                .map(City::parse).sortedByDescending { it.population }.toList()
                        }
                    } catch (_: IOException) { emptyList() }
                    Atlas(lines, cities.ifEmpty { listOf(origin,route.end) }, route)
                }
                failed = value == null
            }
            val data = atlas
            if (data != null) JourneyDetail(data, distance)
            else Body(if (failed) "Choose a new route." else "Preparing your route…")
        }
        JourneyOrigin(encoded, app.preferences, compact = true)
    }
}

internal fun renderJourney(visible: Boolean, resumed: Boolean, failed: Boolean) = visible && resumed && !failed

internal fun journeyDistance(value: Long) = if (value in 1..499L) "< 1 mm" else formatDistance(value)

@Composable
private fun JourneyDetail(atlas: Atlas, distance: Long) {
    val route = atlas.route
    val state = remember(route, distance) { route.progress(distance) }
    val current = remember(atlas, state) {
        val nearest = state.position.nearest(atlas.cities)
        val away = nearest.at.distance(state.position)
        when {
            state.arrived -> route.end.name
            state.covered == 0L -> route.start.name
            away < 10_000_000L -> "Near " + nearest.name
            else -> journeyDistance(away) + " " + nearest.at.directionTo(state.position) + " of " + nearest.name
        }
    }
    Text(route.start.name + " → " + route.end.name, style = meterType.titleLarge)
    Text(journeyDistance(state.covered) + " of " + journeyDistance(route.length),
        style = meterType.titleMedium, color = MaterialTheme.colorScheme.primary)
    LinearProgressIndicator(progress = { state.covered.toFloat()/route.length },
        modifier = Modifier.fillMaxWidth(), color = androidx.compose.ui.graphics.Color(0xFF185EC8),
        trackColor = androidx.compose.ui.graphics.Color(0xFF9CD4FF))
    var visible by remember { mutableStateOf(false) }
    var resumed by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        resumed = true
        onPauseOrDispose { resumed = false }
    }
    Box(Modifier.fillMaxWidth().height(268.dp).onGloballyPositioned {
        visible = !it.boundsInWindow().isEmpty
    }) {
        if (renderJourney(visible, resumed, !state.position.lat.isFinite() || !state.position.lon.isFinite())) {
            JourneyMap(atlas, state, current)
        }
    }
    if (state.arrived) Text("You’ve reached " + current + "!", style = meterType.titleMedium)
    else {
        Text("Now · " + current, style = meterType.titleMedium)
        Body(journeyDistance(state.remaining) + " to go")
    }
    Text((if (route.byRoad) "Estimated road route" else "Direct distance") + " · Virtual journey · Natural Earth",
        style = meterType.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
