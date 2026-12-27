package `in`.ashinsabu.flick.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import java.time.Instant
import java.time.ZoneId
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.withLink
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
    val route = remember(encoded) { Route.decode(encoded)?.takeIf { it.stops.size > 1 } }
    val origin = remember(encoded) { Route.origin(encoded) }
    val alerts = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val log = remember(route) { route?.let { Journal.parse(encoded,it) } }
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
    var info by remember { mutableStateOf(false) }
    var share by remember { mutableStateOf(false) }
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Section("Scroll Journey")
                Text("You've stayed still. Your thumb hasn't.",style=meterType.bodySmall,
                    color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton({ info=true },Modifier.semantics { contentDescription="Journey history and credits" }) { Glyph(Mark.World) }
        }
        val total = lifetime
        if (total == null) {
            Body(if (app.stats.error.collectAsStateWithLifecycle().value) "Distance unavailable" else "Reading lifetime distance…")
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
                JourneyMap(route,total,app.preferences.state.value?.journeySeen ?: 0L,discoveries,focus) {
                    app.preferences.displayedJourney(encoded,it)
                }
            }
            MapCredits()
        }
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(journeyDistance(total),style=meterType.headlineLarge,color=MaterialTheme.colorScheme.primary)
                Body("Lifetime distance")
            }
            if (route != null) TextButton({ share=true }) { Text("Share journey") }
        }
        if (route == null) {
            if (origin != null) Body("Starting in ${origin.name}")
            return@Panel
        }
        val now = route.progress(total)
        val nearby = remember(log,total) {
            discoveries.filter { it.near && kotlin.math.abs(it.distance-total) <= it.city.radius }
                .minByOrNull { it.city.at.angle(now.position) }?.city
                ?.takeIf { it.at.distance(now.position) <= it.radius }
        }
        Column(verticalArrangement=Arrangement.spacedBy(3.dp)) {
            Text(nearby?.let { "Near " + it.label } ?: route.location(now),style=meterType.titleMedium)
            Body("Started in ${route.origin.name}, ${route.origin.country}")
            Body(route.message(now,total))
        }
        var selected by rememberSaveable { mutableStateOf("") }
        val choices = remember(total) { equivalents(total) }
        val choice = choices.find { it.id == selected } ?: choices.first()
        val equivalent = if (total > 0) choice.describe(total) else "Your virtual journey starts at zero."
        if (total > 0) Text(equivalent,Modifier.clickable(enabled=choices.size>1,onClickLabel="Another comparison") {
            selected = choices[(choices.indexOf(choice)+1)%choices.size].id
        },style=meterType.bodyMedium,color=MaterialTheme.colorScheme.primary)
        if (share) JourneyShare(route,total,equivalent) { share=false }
    }
    if (info) AlertDialog(onDismissRequest={ info=false },title={ Text("About Scroll Journey") },
        confirmButton={ TextButton({ info=false }) { Text("Done") } },
        text={
            LazyColumn(verticalArrangement=Arrangement.spacedBy(10.dp)) {
                item { Body("Virtual distances follow great circles. Change your starting city in Settings.") }
                if (route != null) {
                    val now = route.progress(lifetime ?: 0L)

                    val visited = route.visited(now)
                    item {
                        Text("Stops · "+visited.map { it.country }.distinct().size+" countries or territories")
                        Body(visited.map { it.continent }.filter(String::isNotBlank).distinct().joinToString(" · "))
                    }
                    itemsIndexed(discoveries.filter { it.distance <= (lifetime ?: 0L) }.asReversed()) { _,event ->
                        Text(event.description)
                        val date = if (event.time == 0L) "" else
                            " · " + Instant.ofEpochMilli(event.time).atZone(ZoneId.systemDefault()).toLocalDate()
                        Body(event.city.country+" · "+journeyDistance(event.distance)+date)
                    }
                    item { Body("Map tiles are requested from OpenFreeMap. The provider receives your IP address and the areas viewed. Your route is drawn on this device.") }
                }
                item {
                    Body("Offline names and coordinates adapted and indexed from GeoNames.")
                    androidx.compose.foundation.text.BasicText(androidx.compose.ui.text.buildAnnotatedString {
                        withLink(androidx.compose.ui.text.LinkAnnotation.Url("https://www.geonames.org/")) { append("GeoNames") }
                        append("  ·  ")
                        withLink(androidx.compose.ui.text.LinkAnnotation.Url("https://creativecommons.org/licenses/by/4.0/")) {
                            append("CC BY 4.0")
                        }
                    },style=meterType.bodyMedium.copy(color=MaterialTheme.colorScheme.primary))
                }
            }
        })
}

@Composable
private fun MapCredits() {
    androidx.compose.foundation.text.BasicText(androidx.compose.ui.text.buildAnnotatedString {
        withLink(androidx.compose.ui.text.LinkAnnotation.Url("https://openfreemap.org/")) { append("OpenFreeMap") }
        append(" · ")
        withLink(androidx.compose.ui.text.LinkAnnotation.Url("https://openmaptiles.org/")) { append("OpenMapTiles") }
        append(" · ")
        withLink(androidx.compose.ui.text.LinkAnnotation.Url("https://www.openstreetmap.org/copyright")) { append("© OpenStreetMap contributors") }
    }, style = meterType.labelSmall.copy(color=MaterialTheme.colorScheme.onSurfaceVariant))
}
