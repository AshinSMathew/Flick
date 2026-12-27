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
    private var vertex = -1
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
                val closest = markers.map { event ->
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

    private fun layers(style: Style) {
        for (id in listOf("past","leg","origin","stops","here")) {
            val source = GeoJsonSource("flick-$id",EMPTY_GEO)
            style.addSource(source)
            sources[id] = source
        }
        for (outline in listOf(true,false)) for (id in listOf("past","leg")) {
            style.addLayer(LineLayer("flick-$id-$outline","flick-$id").withProperties(
                lineColor(if (outline) NIGHT else LIME),lineWidth(if (outline) 6f else 3.5f),
                lineCap(Property.LINE_CAP_ROUND),lineJoin(Property.LINE_JOIN_ROUND)))
        }
        style.addLayer(CircleLayer("visits","flick-stops").withProperties(
            circleColor(LIME),circleRadius(4f),circleStrokeWidth(1.6f),circleStrokeColor(NIGHT)))
        style.addLayer(CircleLayer("start","flick-origin").withProperties(
            circleColor(NIGHT),circleRadius(6f),circleStrokeWidth(2f),circleStrokeColor(-1)))
        style.addLayer(CircleLayer("halo","flick-here").withProperties(
            circleColor(LIME),circleRadius(20f),circleBlur(.6f),circleOpacity(.42f)))
        style.addImage("flick-arrow",arrow(context))
        symbol = SymbolLayer("virtual-position","flick-here").withProperties(
            iconImage("flick-arrow"),iconAllowOverlap(true),iconIgnorePlacement(true))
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
        destroyed = true
        context.applicationContext.unregisterComponentCallbacks(memory)
        view.onDestroy()
        sources.clear()
        symbol = null
        map = null
    }

    fun centre(point: Point, distance: Long, follow: Boolean) {
        following = follow
        val update = CameraUpdateFactory.newLatLngZoom(point.latLng(),if (follow) followZoom(distance) else 14.0)
        if (ValueAnimator.areAnimatorsEnabled()) map?.easeCamera(update,750) else map?.moveCamera(update)
    }

    fun draw(route: Route, distance: Long, visits: List<Discovery>) {
        if (!active || symbol == null) return
        val now = route.progress(distance)
        val i = now.index
        val end = if (now.laps > 0) route.stops.lastIndex else i
        if (route !== lastPath || vertex != end) {
            sources.getValue("past").setGeoJson(lineData(route.stops.take(end+1).map { it.at }))
            sources.getValue("origin").setGeoJson(geoFeature("Point",route.origin.at.coordinate()))
            lastPath = route
            vertex = end
        }
        val current = visits.binarySearchBy(distance) { it.distance }.let { if (it < 0) -it-2 else it }
        val marker = "${visits.size}/$current"
        if (marker != lastMarker) {
            lastMarker = marker
            markers = listOf(Discovery(route.origin,0,false)) + visits.subList(max(0,current-27),current+1)
            val coords = markers.drop(1).map { it.city.at.coordinate() }
            sources.getValue("stops").setGeoJson(if (coords.isEmpty()) EMPTY_GEO else
                geoFeature("MultiPoint",coords.joinToString(",","[","]")))
        }
        sources.getValue("leg").setGeoJson(lineData(listOf(route.stops[i].at,now.position)))
        sources.getValue("here").setGeoJson(geoFeature("Point",now.position.coordinate()))
        val next = route.stops.getOrNull(i+1)
        val heading = if (next == null) 0f else Math.toDegrees(now.position.bearing(next.at)).toFloat()
        if (heading != lastHeading) {
            symbol?.setProperties(iconRotate(heading))
            lastHeading = heading
        }
        if (following) map?.moveCamera(CameraUpdateFactory.newLatLngZoom(now.position.latLng(),followZoom(distance)))
    }
}
