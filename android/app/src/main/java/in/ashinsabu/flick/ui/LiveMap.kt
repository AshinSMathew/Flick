package `in`.ashinsabu.flick.ui

import android.animation.ValueAnimator
import android.app.ActivityManager
import android.content.Context
import android.content.ComponentCallbacks
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import androidx.core.graphics.createBitmap
import `in`.ashinsabu.flick.journey.*
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.*
import org.maplibre.android.style.layers.PropertyFactory.*
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.android.style.sources.GeoJsonOptions
import kotlinx.coroutines.*
import org.maplibre.android.tile.TileOperation
import kotlin.math.*

internal fun Point.latLng() = LatLng(lat.coerceIn(-85.05112878,85.05112878),lon)

private fun arrow(context: Context): android.graphics.Bitmap {
    val size = (32*context.resources.displayMetrics.density).roundToInt()
    val image = createBitmap(size,size)
    image.density = context.resources.displayMetrics.densityDpi
    val canvas = Canvas(image)
    canvas.scale(size/32f,size/32f)
    val path = Path().apply {
        moveTo(16f,4f)
        lineTo(25f,25f)
        lineTo(16f,21f)
        lineTo(7f,25f)
        close()
    }
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        color = NIGHT
        strokeWidth = 5f
    }
    canvas.drawPath(path,paint)
    paint.style = Paint.Style.FILL
    paint.color = LIME
    canvas.drawPath(path,paint)
    return image
}

internal class LiveMap(
    val context: Context, private val dark: Boolean, initial: Point, distance: Long,
    private val loaded: () -> Unit, private val failure: () -> Unit,
    private val tilesFailed: (Boolean) -> Unit, private val explore: () -> Unit,
    private val inspect: (Discovery) -> Unit
) {
    private var map: MapLibreMap? = null
    private var destroyed = false
    private var active = false
    private val sources = mutableMapOf<String,GeoJsonSource>()
    private var markers = emptyList<Discovery>()
    private var lastPath: Route? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var geometry: Job? = null
    private var vertex = -1
    private var nextVertex = -1
    private var lastMarker = ""
    private var lastHeading = Float.NaN
    private var symbol: SymbolLayer? = null
    var following = true
        private set

    val view: MapView
    private val memory by lazy { object : ComponentCallbacks {
        override fun onConfigurationChanged(newConfig: Configuration) = Unit
        override fun onLowMemory() { if (!destroyed) view.onLowMemory() }
    } }
    init {
        MapLibre.getInstance(context.applicationContext)
        val options = MapLibreMapOptions.createFromAttributes(context)
            .logoEnabled(false).attributionEnabled(false)
            .textureMode(true).compassEnabled(false).rotateGesturesEnabled(false)
            .tiltGesturesEnabled(false).setPrefetchZoomDelta(0)
            .foregroundLoadColor(if (dark) NIGHT else 0xffeef1eb.toInt())
            .camera(CameraPosition.Builder().target(initial.latLng()).zoom(followZoom(distance)).build())
        view = MapView(context,options)
        view.onCreate(null)
        context.applicationContext.registerComponentCallbacks(memory)
        view.setMaximumFps(if (context.getSystemService(ActivityManager::class.java).isLowRamDevice) 30 else 60)
        view.addOnDidFailLoadingMapListener { if (!destroyed) failure() }
        view.addOnTileActionListener { op,_,_,_,_,_,_ ->
            if (!destroyed && op == TileOperation.Error) tilesFailed(true)
        }
        view.getMapAsync { native ->
            if (destroyed) return@getMapAsync
            map = native
            native.addOnCameraMoveStartedListener { reason ->
                if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) {
                    following = false
                    explore()
                }
            }
            native.addOnMapClickListener { at ->
                val tap = native.projection.toScreenLocation(at)
                val closest = markers.asSequence().map { event ->
                    val p = native.projection.toScreenLocation(event.city.at.latLng())
                    event to hypot(tap.x-p.x,tap.y-p.y)
                }.minByOrNull { it.second }
                if (closest != null && closest.second < 24*context.resources.displayMetrics.density) {
                    following = false
                    explore()
                    inspect(closest.first)
                    true
                } else false
            }
            val style = if (dark) "dark" else "positron"
            native.setStyle("https://tiles.openfreemap.org/styles/$style") { data ->
                if (destroyed) return@setStyle
                try {
                    layers(data)
                    loaded()
                } catch (_: RuntimeException) { failure() }
            }
        }
    }

    // Preserve the base style’s zoom stops, filters, labels and road widths.
    private fun improveContrast(style: Style) {
        for (layer in style.layers) {
            val id = layer.id
            when (layer) {
                is BackgroundLayer -> layer.setProperties(backgroundColor(0xff172127.toInt()))
                is FillLayer -> {
                    val color = when (id) {
                        "building" -> 0xff283338
                        "landuse_residential" -> 0xff1d282e
                        "landcover_wood","landuse_park" -> 0xff1d342e
                        "water" -> 0xff102d3c
                        else -> continue
                    }
                    layer.setProperties(fillColor(color.toInt()))
                }
                is LineLayer -> {
                    val color = when (id) {
                        "highway_minor" -> 0xff485960
                        "highway_major_inner" -> 0xff71838a
                        "highway_motorway_inner" -> 0xff9c937e
                        "highway_major_subtle","highway_motorway_subtle" -> 0xff63747d
                        "highway_major_casing","highway_motorway_casing" -> 0xff35434b
                        else -> continue
                    }
                    layer.setProperties(lineColor(color.toInt()))
                }
                is SymbolLayer -> if (id.startsWith("place_") || id.startsWith("highway_name")) {
                    layer.setProperties(textColor(if (id.startsWith("place_")) 0xfff3f6f8.toInt() else 0xffdee8ec.toInt()),
                        textHaloColor(0xff152027.toInt()),textHaloWidth(1.5f))
                }
            }
        }
    }

    private fun layers(style: Style) {
        if (dark) improveContrast(style)
        // Append after the base style, in back-to-front order on every style load.
        for (id in listOf("ahead","next","past","leg","origin","stops","here")) {
            val source = GeoJsonSource("flick-$id",EMPTY_GEO,GeoJsonOptions().withTolerance(0f).withMaxZoom(18))
            style.addSource(source)
            sources[id] = source
        }
        for (id in listOf("ahead","next")) style.addLayer(LineLayer("flick-$id-line","flick-$id").withProperties(
            lineColor(if (dark) 0xffcedda4.toInt() else 0xff526432.toInt()), lineOpacity(.62f),
            lineWidth(3f), lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND)))
        for (outline in listOf(true,false)) for (id in listOf("past","leg")) {
            style.addLayer(LineLayer("flick-$id-$outline","flick-$id").withProperties(
                lineColor(if (outline) NIGHT else LIME),lineWidth(if (outline) 7f else 4.5f),
                lineCap(Property.LINE_CAP_ROUND),lineJoin(Property.LINE_JOIN_ROUND)))
        }
        style.addLayer(CircleLayer("visits","flick-stops").withProperties(
            circleColor(LIME),circleRadius(4f),circleStrokeWidth(1.6f),circleStrokeColor(NIGHT)))
        style.addLayer(CircleLayer("start","flick-origin").withProperties(
            circleColor(NIGHT),circleRadius(5f),circleStrokeWidth(2.5f),circleStrokeColor(LIME)))
        style.addLayer(CircleLayer("halo","flick-here").withProperties(
            circleColor(LIME),circleRadius(20f),circleBlur(.6f),circleOpacity(.42f)))
        style.addImage("flick-arrow",arrow(context))
        symbol = SymbolLayer("virtual-position","flick-here").withProperties(
            iconImage("flick-arrow"),iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),iconAllowOverlap(true),iconIgnorePlacement(true))
        style.addLayer(requireNotNull(symbol))
    }

    fun resume(start: Boolean) {
        if (active == start || destroyed) return
        active = start
        if (start) { view.onStart(); view.onResume() }
        else { view.onPause(); view.onStop() }
    }

    fun close() {
        if (destroyed) return
        resume(false)
        scope.cancel()
        destroyed = true
        context.applicationContext.unregisterComponentCallbacks(memory)
        view.onDestroy()
        sources.clear()
        symbol = null
        map = null
    }

    fun centre(point: Point) {
        following = false
        val update = CameraUpdateFactory.newLatLngZoom(point.latLng(),14.0)
        if (ValueAnimator.areAnimatorsEnabled()) map?.easeCamera(update,750) else map?.moveCamera(update)
    }

    private fun camera(route: Route, d: Long): org.maplibre.android.camera.CameraUpdate {
        if (route.points.isEmpty()) return CameraUpdateFactory.newLatLngZoom(route.origin.at.latLng(),15.0)
        val position = CameraPosition.Builder().target(route.progress(d).position.latLng())
            .bearing(route.heading(d,40)).zoom(followZoom(d)).tilt(16.0)
            .padding(0.0,view.height*.16,0.0,0.0).build()
        return CameraUpdateFactory.newCameraPosition(position)
    }

    fun recenter(route: Route, d: Long) {
        following = true
        val update = camera(route,d)
        if (ValueAnimator.areAnimatorsEnabled()) map?.easeCamera(update,650) else map?.moveCamera(update)
    }

    fun draw(route: Route, distance: Long, visits: List<Discovery>) {
        if (!active || symbol == null) return
        if (route.points.isEmpty()) {
            sources.getValue("origin").setGeoJson(geoFeature("Point",route.origin.at.coordinate()))
            return
        }
        val now = route.progress(distance)
        val i = now.index
        // Keep the large static trail off the frame loop. Only a short tail moves.
        val end = i / 64 * 64
        if (route !== lastPath || vertex != end) {
            geometry?.cancel()
            geometry = scope.launch {
                val past = withContext(Dispatchers.Default) { lineData(route.points.subList(0,end+1)) }
                sources.getValue("past").setGeoJson(past)
            }
            sources.getValue("origin").setGeoJson(geoFeature("Point",route.points.first().coordinate()))
            lastPath = route
            vertex = end
            nextVertex = -1
            lastMarker = ""
        }
        val current = visits.binarySearchBy(distance) { it.distance }.let { if (it < 0) -it-2 else it }
        val marker = "${visits.size}/$current"
        if (marker != lastMarker) {
            lastMarker = marker
            val recent = visits.subList(max(0, current - 27), current + 1)
            markers = listOf(Discovery(route.origin.copy(at = route.points.first()), 0, false)) + recent
            val coords = recent.map { it.city.at.coordinate() }
            sources.getValue("stops").setGeoJson(if (coords.isEmpty()) EMPTY_GEO else
                geoFeature("MultiPoint",coords.joinToString(",","[","]")))
        }
        sources.getValue("leg").setGeoJson(lineData(route.points.subList(end,i+1) + now.position))
        if (i != nextVertex) {
            nextVertex = i
            sources.getValue("ahead").setGeoJson(lineData(
                route.points.subList(i+1,min(route.points.size,i+192))))
        }
        val next = route.points.getOrNull(i+1)
        sources.getValue("next").setGeoJson(if (next == null) EMPTY_GEO else lineData(listOf(now.position,next)))
        sources.getValue("here").setGeoJson(geoFeature("Point",now.position.coordinate()))
        val heading = route.heading(distance).toFloat()
        if (heading != lastHeading) {
            symbol?.setProperties(iconRotate(heading))
            lastHeading = heading
        }
        if (following) map?.moveCamera(camera(route,distance))
    }
}
