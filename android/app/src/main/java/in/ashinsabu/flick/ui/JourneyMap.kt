package `in`.ashinsabu.flick.ui

import android.animation.ValueAnimator
import android.widget.FrameLayout
import android.view.MotionEvent
import android.view.ViewConfiguration
import kotlin.math.abs
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleResumeEffect
import `in`.ashinsabu.flick.journey.*
import kotlinx.coroutines.delay

// Vertical swipes scroll Home. Horizontal drags and multi-touch stay with the map.
private class GestureHost(context: android.content.Context) : FrameLayout(context) {
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var x = 0f
    private var y = 0f
    private var captured = false
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                x = event.x
                y = event.y
                captured = false
                parent.requestDisallowInterceptTouchEvent(false)
            }
            MotionEvent.ACTION_POINTER_DOWN -> captured = true
            MotionEvent.ACTION_MOVE -> if (abs(event.x-x)>slop && abs(event.x-x)>abs(event.y-y)) captured = true
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_UP -> captured = false
        }
        parent.requestDisallowInterceptTouchEvent(captured)
        return super.dispatchTouchEvent(event)
    }
}

internal fun renderJourney(visible: Boolean, resumed: Boolean, failed: Boolean) = visible && resumed && !failed

@Composable
internal fun JourneyMap(route: Route, total: Long, previous: Long, visits: List<Discovery>,
                        focus: Discovery?, onDisplay: (Long) -> Unit) {
    val dark = MaterialTheme.colorScheme.surface.luminance() < .5f
    var visible by remember { mutableStateOf(false) }
    var resumed by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    var displayed by remember { mutableLongStateOf(if (previous in 1..total) previous else total) }
    val save by rememberUpdatedState(onDisplay)
    LifecycleResumeEffect(Unit) {
        resumed = true
        onPauseOrDispose { resumed = false }
    }
    Box(Modifier.fillMaxWidth().height(290.dp).clip(MaterialTheme.shapes.large)
        .background(MaterialTheme.colorScheme.surfaceVariant)
        .onGloballyPositioned { visible = !it.boundsInWindow().isEmpty }
        .semantics { contentDescription = "Virtual journey map. " + (if (route.points.isEmpty()) route.origin.label else route.location(route.progress(total))) }) {
        key(dark,retry) {
            var live by remember { mutableStateOf<LiveMap?>(null) }
            var loaded by remember { mutableStateOf(false) }
            var failed by remember { mutableStateOf(false) }
            var missing by remember { mutableStateOf(false) }
            var exploring by remember { mutableStateOf(false) }
            var selected by remember { mutableStateOf<Discovery?>(null) }
            val active = renderJourney(visible,resumed,failed)
            if (!failed && (active || live != null)) {
                AndroidView(factory = { context ->
                    val container = GestureHost(context)
                    try {
                        val renderer = LiveMap(context,dark,if (route.points.isEmpty()) route.origin.at else route.progress(displayed).position,displayed,
                            { loaded=true }, { failed=true }, { missing=it },
                            { exploring=true; selected=null }, { selected=it })
                        container.addView(renderer.view)
                        live = renderer
                    } catch (_: LinkageError) { failed=true }
                    catch (_: RuntimeException) { failed=true }
                    container
                },modifier=Modifier.fillMaxSize(),onRelease={ live?.close(); live=null })
            }
            DisposableEffect(live,active) {
                val instance = live
                instance?.resume(active)
                onDispose { instance?.resume(false) }
            }
            LaunchedEffect(active,loaded) {
                if (active && !loaded) {
                    delay(18_000)
                    if (!loaded) failed=true
                }
            }
            LaunchedEffect(active,loaded,focus) {
                if (active && loaded && focus != null) {
                    exploring=true
                    selected=focus
                    live?.centre(focus.city.at)
                }
            }
            LaunchedEffect(active,loaded,route,total,visits) {
                val renderer = live ?: return@LaunchedEffect
                if (!active || !loaded) return@LaunchedEffect
                val start = displayed.coerceIn(0,total)
                fun draw(value: Long) {
                    displayed = value
                    renderer.draw(route,value,visits)
                }
                try {
                    if (total-start in 1..250_000_000L && ValueAnimator.areAnimatorsEnabled()) {
                        animate(0f,1f,animationSpec=tween(780,easing=FastOutSlowInEasing)) { t,_ ->
                            draw(start+((total-start)*t.toDouble()).toLong().coerceIn(0,total-start))
                        }
                    }
                    draw(total)
                    if (previous != total) save(total)
                } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (_: RuntimeException) {
                    failed=true
                }
            }
            val cover by animateFloatAsState(if (loaded) 0f else 1f,tween(320),label="Map reveal")
            if (!failed && cover > 0f) Box(Modifier.fillMaxSize()
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha=cover)),contentAlignment=Alignment.Center) {
                if (active && !loaded) CircularProgressIndicator(Modifier.size(24.dp))
            }
            if (failed || missing) {
                Surface(Modifier.align(if (failed) Alignment.Center else Alignment.TopStart).padding(8.dp),
                    shape=MaterialTheme.shapes.medium) {
                    TextButton({ retry++ }) { Text(if (failed) "Map unavailable · Retry" else "Retry tiles") }
                }
            }
            if (exploring && !failed) {
                IconButton({
                    exploring=false
                    selected=null
                    live?.recenter(route,total)
                },Modifier.align(Alignment.TopEnd).padding(4.dp).size(48.dp)
                    .semantics { contentDescription = "Recenter journey" }) {
                    Box(Modifier.size(36.dp).background(MaterialTheme.colorScheme.surface, CircleShape),
                        contentAlignment=Alignment.Center) {
                        val ink = MaterialTheme.colorScheme.primary
                        Canvas(Modifier.size(22.dp)) {
                            val r = size.minDimension/2
                            val width = 1.8.dp.toPx()
                            drawCircle(ink,r*.68f,style=Stroke(width))
                            drawCircle(ink,r*.28f)
                            for (d in listOf(Offset(r,0f),Offset(-r,0f),Offset(0f,r),Offset(0f,-r)))
                                drawLine(ink,center+d*.68f,center+d,width)
                        }
                    }
                }
            }
            Surface(modifier = Modifier.align(Alignment.BottomEnd).padding(5.dp),
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surface.copy(alpha = .94f)) {
                Box(Modifier.padding(horizontal = 6.dp,vertical = 2.dp)) { MapCredits() }
            }
            selected?.let { event ->
                Surface(Modifier.align(Alignment.BottomCenter).padding(start=8.dp,end=8.dp,bottom=40.dp),
                    shape=MaterialTheme.shapes.medium) {
                    Text(if (event.distance==0L) "Started in "+event.city.name
                        else event.description+" · "+journeyDistance(event.distance),
                        Modifier.padding(10.dp),style=meterType.labelMedium)
                }
            }
        }
    }
}
