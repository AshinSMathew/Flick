package `in`.ashinsabu.flick.ui

import android.animation.ValueAnimator
import android.graphics.Bitmap
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import `in`.ashinsabu.flick.journey.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.conflate
import kotlin.math.*

internal fun renderJourney(visible: Boolean, resumed: Boolean, failed: Boolean) = visible && resumed && !failed
private class SurfaceFrame(val image: Bitmap, val view: Camera)

@Composable
internal fun JourneyMap(route: Route?, total: Long, previous: Long = 0L, onDisplay: (Long) -> Unit = {}) {
    val context = LocalContext.current.applicationContext
    var visible by remember { mutableStateOf(false) }
    var resumed by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var surface by remember { mutableStateOf<SurfaceFrame?>(null) }
    val target = remember(route,total) { frame(route,total) }
    var camera by remember {
        val prior = if (previous in 1 until total) frame(route,previous) else target
        mutableStateOf(prior)
    }
    var moving by remember { mutableStateOf(false) }
    var manual by remember { mutableStateOf(false) }
    var inspecting by remember { mutableStateOf<City?>(null) }
    var showCurrent by remember { mutableStateOf(false) }
    var travelled by rememberSaveable { mutableLongStateOf(previous.coerceIn(0L,total)) }
    var revealed by rememberSaveable { mutableStateOf(false) }
    var fade by remember { mutableFloatStateOf(if (revealed) 1f else 0f) }
    val currentRoute by rememberUpdatedState(route)
    val currentTotal by rememberUpdatedState(total)
    LifecycleResumeEffect(Unit) {
        resumed = true
        onPauseOrDispose { resumed = false }
    }
    val record by rememberUpdatedState(onDisplay)
    val active = renderJourney(visible,resumed,failed)
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        try {
            val world = withContext(Dispatchers.IO) { Earth.load(context) }
            snapshotFlow { camera.centre to moving }.conflate().collect { (point, fast) ->
                val size = if (fast) (if (world.low) 144 else 224) else (if (world.low) 320 else 640)
                val view = Camera(point,1f)
                if (surface?.view != view || surface?.image?.width != size) {
                    val bitmap = withContext(Dispatchers.Default) { world.sphere(view,size) }
                    surface = SurfaceFrame(bitmap,view)
                }
            }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { failed = true }
        catch (_: OutOfMemoryError) { failed = true }
    }
    LaunchedEffect(active,surface != null,total,route,manual) {
        if (!active || surface == null) return@LaunchedEffect
        val start = travelled.coerceAtMost(total)
        val initial = !revealed
        val before = camera
        val pan = before.centre.angle(target.centre) > .001
        if (!manual && ValueAnimator.areAnimatorsEnabled() && (initial || start != total || before != target)) {
            moving = pan
            animate(0f,1f,animationSpec = tween(if (initial) 1250 else 850)) { t,_ ->
                if (manual) return@animate
                travelled = start+((total-start)*t.toDouble()).toLong().coerceIn(0,total-start)
                if (initial) fade = t
                camera = if (pan) before.toward(target,t) else target
            }
        }
        if (!manual) {
            moving = false
            camera = target
        }
        travelled = total
        fade = 1f
        revealed = true
        if (total != previous) record(total)
    }
    Box(Modifier.fillMaxWidth().height(268.dp).clip(MaterialTheme.shapes.large)
        .background(Color(NIGHT)).onGloballyPositioned { visible = !it.boundsInWindow().isEmpty }) {
        val here = route?.location(route.progress(total))
        if (failed) {
            Text(here ?: "Globe unavailable",Modifier.align(Alignment.Center),color=Color.White)
            return@Box
        }
        val loaded = surface
        if (loaded == null) {
            if (active) CircularProgressIndicator(Modifier.size(24.dp).align(Alignment.Center),color=Color(LIME))
            return@Box
        }
        Canvas(Modifier.fillMaxSize().semantics {
            contentDescription = "Virtual Earth" + (here?.let { ". $it" } ?: "")
        }.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed=false)
                var dragging = false
                do {
                    val event = awaitPointerEvent()
                    val pointer = event.changes.first()
                    if (pointer.isConsumed) break
                    val delta = pointer.position-down.position
                    if (!dragging && (event.changes.size > 1 || delta.getDistance() > viewConfiguration.touchSlop)) {
                        if (event.changes.size == 1 && abs(delta.y) > abs(delta.x)) break
                        dragging = true
                        moving = true
                        manual = true
                        inspecting = null
                        showCurrent = false
                    }
                    val r = min(size.width,size.height)*.414f*camera.zoom
                    if (dragging) {
                        val pan = event.calculatePan()
                        val lat = (camera.centre.lat+pan.y*60/r).coerceIn(-89.99,89.99)
                        val lon = (camera.centre.lon-pan.x*60/r+540)%360-180
                        camera = Camera(Point(lat,lon),(camera.zoom*event.calculateZoom()).coerceIn(.85f,12f))
                        event.changes.forEach { it.consume() }
                    } else if (pointer.changedToUpIgnoreConsumed()) {
                        val trip = currentRoute ?: break
                        val tap = pointer.position-Offset(size.width*.5f,size.height*.5f)
                        val at = trip.progress(currentTotal).position
                        fun distance(p: Point) = camera.project(p,r)?.minus(tap)?.getDistance() ?: Float.MAX_VALUE
                        val match = markers(trip,currentTotal).filter { distance(it.at)<24.dp.toPx() }.minByOrNull { distance(it.at) }
                        val currentHit = distance(at) < 24.dp.toPx() &&
                            (match == null || distance(at) < distance(match.at) || inspecting == match)
                        showCurrent = currentHit && !showCurrent
                        inspecting = if (currentHit || inspecting == match) null else match
                        if (match != null || currentHit) {
                            manual = true
                            pointer.consume()
                        }
                    }
                } while (event.changes.any { it.pressed })
                if (manual) moving = false
            }
        }) {
            val reveal = .88f+.12f*fade
            val r = size.minDimension*.414f*camera.zoom*reveal
            val canvas = drawContext.canvas.nativeCanvas
            if (fade < 1f) canvas.saveLayerAlpha(0f,0f,size.width,size.height,(fade*510).toInt().coerceIn(0,255))
            else canvas.save()
            canvas.translate(center.x,center.y)
            canvas.earth(loaded.image,loaded.view,r,density,route,travelled)
            canvas.restore()
        }
        val label = when {
            showCurrent -> "Now · $here · " + journeyDistance(total)
            inspecting != null -> inspecting?.let { city ->
                val i = route?.stops?.indexOf(city) ?: -1
                val distance = if (i <= 0) "Origin" else journeyDistance(requireNotNull(route).offsets[i])
                "${city.label} · $distance"
            }
            else -> here
        }
        if (label != null) Text(label,Modifier.align(Alignment.BottomCenter).padding(8.dp)
            .alpha(((fade-.5f)*2).coerceIn(0f,1f)).background(Color(0xdd080f11),MaterialTheme.shapes.medium)
            .padding(10.dp,5.dp),color=Color.White,style=meterType.labelMedium)
        if (manual) TextButton({ inspecting=null; showCurrent=false; manual=false },Modifier.align(Alignment.TopEnd),
            colors=ButtonDefaults.textButtonColors(containerColor=Color(0xdd080f11),contentColor=Color(LIME))) {
            Text("Recenter")
        }
    }
}
