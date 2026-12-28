package `in`.ashinsabu.flick.ui

import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.ashinsabu.flick.FlickApp
import `in`.ashinsabu.flick.formatDistance
import `in`.ashinsabu.flick.journey.*

internal fun journeyDistance(value: Long) = when (value) {
    0L -> "0 m"
    in 1..499L -> "< 1 mm"
    else -> formatDistance(value)
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun ScrollJourney(encoded: String) {
    val app = LocalContext.current.applicationContext as FlickApp
    val lifetime by app.stats.lifetime.collectAsStateWithLifecycle()
    val origin = remember(encoded) { Route.origin(encoded) }
    val journal by app.roadJournal.collectAsStateWithLifecycle()
    val log = journal?.takeIf { it.route.origin == origin }
    val route = log?.route
    val retryPending by app.roadRetryPending.collectAsStateWithLifecycle()
    val preview = remember(origin) { origin?.let { Route(it, 0L) } }
    val discoveries = log?.entries.orEmpty()
    val request by app.journeyFocus.collectAsStateWithLifecycle()
    val bring = remember { BringIntoViewRequester() }
    var focus by remember(origin) { mutableStateOf<Discovery?>(null) }
    LaunchedEffect(request,log,lifetime != null) {
        if (request != null && lifetime != null && log != null) {
            focus = discoveries.find { it.key == request && it.distance <= (lifetime ?: 0L) }
            bring.bringIntoView()
            app.journeyFocus.value = null
        }
    }
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Section("Scroll Journey")
                Text("You've stayed still. Your thumb hasn't.",style=meterType.bodySmall,
                    color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        val total = lifetime
        if (total == null) {
            if (app.stats.error.collectAsStateWithLifecycle().value) Body("Distance unavailable")
            else FlickLoader(Modifier.fillMaxWidth())
            return@Panel
        }
        val mapRoute = route ?: preview
        if (mapRoute != null) key(origin?.at) {
            Box(Modifier.bringIntoViewRequester(bring)) {
                JourneyMap(mapRoute,minOf(total,mapRoute.length),app.preferences.state.value?.journeySeen ?: 0L,discoveries,focus) {
                    app.preferences.displayedJourney(encoded,it)
                }
            }
        }
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(journeyDistance(total),style=meterType.headlineLarge,color=MaterialTheme.colorScheme.primary)
                Body("Lifetime distance")
            }
        }
        if (origin == null) return@Panel
        val allocated = minOf(total, route?.length ?: 0L)
        Column(verticalArrangement=Arrangement.spacedBy(3.dp)) {
            Body("Started at " + origin.label)
            if (route != null && route.points.isNotEmpty() && allocated == total) {
                val now = route.progress(allocated)
                val nearby = remember(log,allocated) {
                    discoveries.asSequence().filter { kotlin.math.abs(it.distance-allocated) <= 3*KM }
                        .map { it.city }.filter { it.at.distance(now.position) <= it.radius }
                        .minByOrNull { it.at.angle(now.position) }
                }
                val current = nearby ?: origin.takeIf { it.at.distance(now.position) <= it.radius }
                val location = current?.let { "Currently near " + it.label } ?: route.location(now)
                Text(location,style=meterType.titleMedium)
                route.road(now)?.let { Body("Travelling along $it") }
            }
            if (retryPending && (route == null || route.points.isEmpty() || allocated < total)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Distance saved. We’ll retry the route automatically.",Modifier.weight(1f),style=meterType.bodySmall,
                        color=MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton({ app.roadRetry.value++ }) { Text("Retry") }
                }
            }
        }
    }
}
