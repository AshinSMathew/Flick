package `in`.ashinsabu.flick.ui

import android.graphics.Paint
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import android.graphics.Path
import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import `in`.ashinsabu.flick.journey.*
import kotlin.math.*

private const val BLUE = 0xFF185EC8.toInt()

@Composable
internal fun JourneyMap(atlas: Atlas, progress: Progress, current: String) {
    val dark = MaterialTheme.colorScheme.surface.luminance() < .5f
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var localView by remember { mutableStateOf(false) }
    val moved = zoom != 1f || pan != Offset.Zero
    val route = atlas.route
    val frame = remember(route) { Animatable(.83f) }
    LaunchedEffect(route) { frame.animateTo(1f,tween(380)) }
    val travelled = remember(route, progress) {
        route.path.take(progress.vertex+1) + progress.position
    }
    val focus = remember(route, progress, localView) {
        if (!localView) route.path else {
            val here = progress.position
            // Centre on the traveller with a local view down to street scale.
            val radius = (progress.covered.coerceAtLeast(20_000_000L).coerceAtMost(2_000_000_000L) / 111195e6)
            listOf(here.copy(lat = here.lat - radius), here.copy(lat = here.lat + radius))
        }
    }
    Box(Modifier.fillMaxSize().clip(MaterialTheme.shapes.large)
        .background(if (dark) Color(0xFF182531) else Color(0xFFE8EEE9))) {
        Canvas(Modifier.fillMaxSize().semantics { contentDescription =
            "Virtual route from " + route.start.name + " to " + route.end.name + ". Now " + current }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var active = false
                    var delta = Offset.Zero
                    do {
                        val event = awaitPointerEvent()
                        if (event.changes.any { it.isConsumed }) break
                        val shift = event.calculatePan()
                        delta += shift
                        if (event.changes.size > 1) active = true
                        if (!active && delta.getDistance() > viewConfiguration.touchSlop) {
                            if (abs(delta.y) > abs(delta.x)) break
                            active = true
                        }
                        if (active) {
                            val next = (zoom * event.calculateZoom()).coerceIn(.25f,32f)
                            val pivot = event.calculateCentroid() - Offset(size.width/2f,size.height*.46f)
                            if (pivot.x.isFinite()) pan = pivot + (pan-pivot)*(next/zoom) + shift
                            zoom = next
                            event.changes.forEach { it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }) {
            if (size.width <= 0 || size.height <= 0) return@Canvas
            val map = Projector(focus, size.width, size.height, zoom * frame.value, pan)
            val canvas = drawContext.canvas.nativeCanvas
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
            val path = Path()
            fun trace(points: List<Point>) {
                path.rewind()
                var prev = points.first()
                path.moveTo(map.x(prev), map.y(prev))
                for (i in 1 until points.size) {
                    val p = points[i]
                    if (abs(map.x(p)-map.x(prev)) > map.halfWorld) path.moveTo(map.x(p),map.y(p))
                    else path.lineTo(map.x(p),map.y(p))
                    prev = p
                }
            }
            fun stroke(color: Int, width: Float) {
                paint.color = color
                paint.strokeWidth = width*density
                canvas.drawPath(path,paint)
            }
            for (line in atlas.lines) {
                if (!map.visible(line)) continue
                trace(line.points)
                when (line.type) {
                    0 -> stroke(if (dark) 0xFF617E81.toInt() else 0xFF9CBFAE.toInt(),1.4f)
                    1 -> stroke(if (dark) 0xFF344757.toInt() else 0xFFFFFFFF.toInt(),1.5f)
                    else -> stroke(if (dark) 0xFF496074.toInt() else 0xFFFDF9E9.toInt(),2.7f)
                }
            }
            trace(route.path)
            stroke(if (dark) 0xFF142E50.toInt() else -1,9f)
            stroke(0xFF93CDFF.toInt(),6f)
            if (progress.covered > 0L) {
                trace(travelled)
                stroke(BLUE,6f)
            }
            paint.style = Paint.Style.FILL
            fun dot(point: Point, radius: Float, color: Int) {
                paint.color = color
                canvas.drawCircle(map.x(point),map.y(point),radius*density,paint)
            }
            val start = route.start
            val next = route.end
            dot(next.at,5f,BLUE)
            dot(next.at,3f,-1)
            dot(start.at,7f,-1)
            dot(start.at,4.5f,0xFF162A43.toInt())
            dot(progress.position,18f,0x402876F8)
            dot(progress.position,10f,-1)
            dot(progress.position,7.5f,BLUE)

            // Choose a round metric scale near a quarter of the map width.
            val metres = map.metresPerPixel * size.width * .23
            val unit = 10.0.pow(floor(log10(metres)))
            val bar = unit * when {
                metres >= 5*unit -> 5
                metres >= 2*unit -> 2
                else -> 1
            }
            val left = 16*density
            val bottom = size.height - 18*density
            val right = left + (bar / map.metresPerPixel).toFloat()
            paint.color = if (dark) -1 else 0xFF162A43.toInt()
            paint.textSize = 11*density
            paint.strokeWidth = 2*density
            canvas.drawLine(left,bottom,right,bottom,paint)
            canvas.drawLine(left,bottom-4*density,left,bottom,paint)
            canvas.drawLine(right,bottom-4*density,right,bottom,paint)
            val caption = when {
                bar >= 1000 -> (bar/1000).roundToInt().toString()+" km"
                bar < 1 -> (bar*100).roundToInt().toString()+" cm"
                else -> bar.roundToInt().toString()+" m"
            }
            canvas.drawText(caption,left,bottom-9*density,paint)
            val occupied = mutableListOf(RectF(size.width-130*density,size.height-64*density,size.width,size.height))
            occupied.add(RectF(0f,bottom-30*density,right+40*density,size.height))
            paint.textAlign = Paint.Align.CENTER
            fun label(p: Point, name: String, primary: Boolean) {
                val x = map.x(p)
                val y = map.y(p)
                if (name.isBlank() || x !in 0f..size.width || y !in 0f..size.height) return
                paint.textSize = (if (primary) 12 else 11)*density
                paint.isFakeBoldText = primary
                val half = paint.measureText(name)/2+7*density
                if (half*2 >= size.width) return
                val center = x.coerceIn(half,size.width-half)
                for (dy in if (p == progress.position) listOf(-29,29) else listOf(26,-26)) {
                    val cy = y + dy*density
                    val box = RectF(center-half,cy-11*density,center+half,cy+11*density)
                    if (box.top < 0 || box.bottom > size.height || occupied.any { RectF.intersects(it,box) }) continue
                    occupied.add(box)
                    paint.color = if (p == progress.position) BLUE else if (dark) 0xEB101923.toInt() else 0xEBFFFFFF.toInt()
                    canvas.drawRoundRect(box,7*density,7*density,paint)
                    paint.color = if (dark || p == progress.position) -1 else 0xFF233A4C.toInt()
                    canvas.drawText(name,center,cy-(paint.ascent()+paint.descent())/2,paint)
                    if (!primary) dot(p,2f,paint.color)
                    break
                }
            }
            label(progress.position,when {
                progress.arrived -> next.name
                progress.covered == 0L -> start.name
                else -> "Now"
            },true)
            if (start.at != progress.position) label(start.at,start.name,true)
            if (!progress.arrived) label(next.at,next.name,true)
            for (city in atlas.cities) {
                if (occupied.size >= 9) break
                if (city != next && city != start && city.at != progress.position) label(city.at,city.name,false)
            }
        }
        FilledTonalButton(onClick = {
            localView = !moved && !localView
            pan = Offset.Zero
            zoom = 1f
        }, modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp)) {
            Text(if (moved || localView) "Full route" else "Zoom to me")
        }
    }
}

// Local projection with a wrapped longitude axis for countries spanning the date line.
internal class Projector(points: List<Point>, val width: Float, val height: Float, zoom: Float, pan: Offset) {
    private val origin = points.first().lon
    private fun wrap(lon: Double) = (lon-origin+540)%360-180
    private val west = points.minOf { wrap(it.lon) }
    private val east = points.maxOf { wrap(it.lon) }
    private val north = points.maxOf { it.lat }
    private val south = points.minOf { it.lat }
    private val lat = (north+south)/2
    private val lon = (east+west)/2
    private val aspect = cos(Math.toRadians(lat)).coerceAtLeast(.01)
    private val minSpan = if (points.size == 2 && points.first() == points.last()) .04 else .0003
    private val scale = zoom * .58 * min(width/max(minSpan,(east-west)*aspect),height/max(minSpan,north-south))
    val metresPerPixel = 111195.08 / scale
    private val dx = width/2+pan.x
    private val dy = height*.46f+pan.y
    val halfWorld = 180*aspect*scale
    private fun x(lng: Double) = ((wrap(lng)-lon)*aspect*scale+dx).toFloat()
    private fun y(value: Double) = ((lat-value)*scale+dy).toFloat()
    fun x(p: Point) = x(p.lon)
    fun y(p: Point) = y(p.lat)
    fun visible(line: MapLine) = y(line.north) <= height && y(line.south) >= 0 &&
        (line.east-line.west > 180 || x(line.west)>x(line.east) || x(line.west)<=width && x(line.east)>=0)
}
