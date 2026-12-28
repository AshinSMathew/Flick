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
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
    val alerts = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val journal by app.roadJournal.collectAsStateWithLifecycle()
    val log = journal?.takeIf { it.route.origin == origin }
    val route = log?.route
    val busy by app.routingBusy.collectAsStateWithLifecycle()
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
        if (origin == null) {
            StartingCityPicker(app.places,null) { city ->
                val saved = app.preferences.saveJourney(city.encode(), expected=encoded)
                if (saved && Build.VERSION.SDK_INT >= 33 &&
                    app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    alerts.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                saved
            }
        }
        if (route != null) key(origin?.at) {
            Box(Modifier.bringIntoViewRequester(bring)) {
                JourneyMap(route,minOf(total,route.length),app.preferences.state.value?.journeySeen ?: 0L,discoveries,focus) {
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
            if (route == null || route.points.isEmpty() || allocated < total) {
                var stalled by remember(origin, busy, route == null) { mutableStateOf(false) }
                if ((busy || route == null) && !stalled) {
                    LaunchedEffect(Unit) {
                        kotlinx.coroutines.delay(35_000)
                        stalled = true
                    }
                    if (route == null) FlickLoader(Modifier.fillMaxWidth())
                }
                else Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Journey temporarily unavailable",Modifier.weight(1f),style=meterType.bodySmall,
                        color=MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton({ stalled = false; app.roadRetry.value++ }) { Text("Retry") }
                }
            }
        }
    }
}
