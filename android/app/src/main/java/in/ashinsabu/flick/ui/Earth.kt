package `in`.ashinsabu.flick.ui

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.RectF
import androidx.compose.ui.geometry.Offset
import `in`.ashinsabu.flick.journey.*
import kotlinx.coroutines.*
import kotlin.math.*

internal const val LIME = 0xffc6f135.toInt()
internal const val NIGHT = 0xff080f11.toInt()

internal data class Camera(val centre: Point, val zoom: Float) {
    private val pitch = Math.toRadians(centre.lat)
    val up = sin(pitch)
    val front = cos(pitch)
    fun project(at: Point, radius: Float): Offset? {
        val lat = Math.toRadians(at.lat)
        val lon = Math.toRadians(at.lon-centre.lon)
        val z = cos(lat)*cos(lon)
        if (front*z + up*sin(lat) < 0) return null
        return Offset((radius*cos(lat)*sin(lon)).toFloat(), (radius*(up*z-front*sin(lat))).toFloat())
    }

    fun toward(other: Camera, t: Float) = Camera(centre.toward(other.centre,t.toDouble()),
        zoom + (other.zoom-zoom)*t)
}

internal fun frame(route: Route?, total: Long): Camera {
    if (route == null) return Camera(Point(17.0,-20.0),1f)
    val km = total.toDouble()/KM
    val focus = route.progress(if (km < 9000) total/2 else total).position
    val zoom = when {
        km < 1 -> 1.04
        km < 100 -> 1.04 + log10(km)*2.48
        else -> (7100/km).coerceIn(1.0,6.0)
    }
    return Camera(focus,zoom.toFloat())
}

// One byte per texel. Inverse orthographic projection intersects each view ray
// with the front hemisphere of the same unit sphere used by Camera.project.
internal class Earth private constructor(val low: Boolean, private val width: Int,
                                         private val height: Int, private val land: ByteArray) {
    companion object {
        private var cache = java.lang.ref.WeakReference<Earth>(null)
        @Synchronized fun load(context: Context): Earth {
            cache.get()?.let { return it }
            val low = context.getSystemService(ActivityManager::class.java).isLowRamDevice
            val options = BitmapFactory.Options().apply { inSampleSize = if (low) 4 else 2 }
            val map = context.assets.open("journey/earth.webp").use {
                requireNotNull(BitmapFactory.decodeStream(it,null,options))
            }
            val w = map.width
            val h = map.height
            val row = IntArray(w)
            val pixels = ByteArray(w*h)
            for (y in 0 until h) {
                map.getPixels(row,0,w,0,y,w,1)
                for (x in row.indices) pixels[y*w+x] = row[x].toByte()
            }
            map.recycle()
            return Earth(low,w,h,pixels).also { cache = java.lang.ref.WeakReference(it) }
        }
    }

    // Use a lookup table in the inner loop to keep drag frames inexpensive.
    private val arc = DoubleArray(8193) { asin(it/4096.0-1)/PI }
    private val longitude = DoubleArray(4097) { atan(it/4096.0)/(2*PI) }
    private fun longitude(x: Double, z: Double): Double {
        if (x == 0.0 && z == 0.0) return 0.0
        val a = if (abs(x) <= abs(z)) longitude[(abs(x/z)*4096).roundToInt()]
            else .25-longitude[(abs(z/x)*4096).roundToInt()]
        val theta = if (z < 0) .5-a else a
        return if (x < 0) -theta else theta
    }
    private fun latitude(y: Double) = arc[(4096+y*4096).roundToInt().coerceIn(0,8192)]
    suspend fun sphere(camera: Camera, size: Int): Bitmap {
        val pixels = IntArray(size*size)
        val origin = .5+camera.centre.lon/360
        val step = 2.0/size
        val job = currentCoroutineContext()
        for (j in 0 until size) {
            job.ensureActive()
            val y = 1-(j+.5)*step
            for (i in 0 until size) {
                val x = (i+.5)*step-1
                val depth = 1-x*x-y*y
                if (depth <= 0) continue
                val z = sqrt(depth)
                val lat = latitude(y*camera.front+z*camera.up)
                val lon = longitude(x,z*camera.front-y*camera.up)+origin
                val u = ((lon+1)*width).toInt()%width
                val v = ((.5-lat)*height).toInt().coerceIn(0,height-1)
                val sample = land[v*width+u].toInt() and 255
                val light = .25+.75*max(0.0,.77*z+.49*y-.4*x)
                val rim = (1-z)*(1-z)
                val t = max(0,sample-65)*light
                val red = (7+10*light+.79*t+43*rim).toInt()
                val green = (15+27*light+.96*t+87*rim).toInt()
                val blue = (23+36*light+.62*t+84*rim).toInt()
                pixels[j*size+i] = -0x1000000 or (red shl 16) or (green shl 8) or blue
            }
        }
        return Bitmap.createBitmap(pixels,size,size,Bitmap.Config.ARGB_8888)
    }
}

internal fun markers(route: Route, total: Long): List<City> {
    val visited = route.visited(route.progress(total))
    return listOf(route.origin)+visited.drop(1).takeLast(10)
}

// Canvas origin is the centre of the globe. All measurements except geographic
// distances are in output pixels, shared by the live view and exported card.
internal fun Canvas.earth(bitmap: Bitmap, view: Camera, radius: Float, unit: Float,
                          route: Route?, total: Long) {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    fun glow(x: Float, y: Float, r: Float, color: Int) {
        paint.shader = RadialGradient(x,y,r,color,0,Shader.TileMode.CLAMP)
        drawCircle(x,y,r,paint)
        paint.shader = null
    }
    glow(0f,0f,radius*1.22f,0x9947a89a.toInt())
    drawBitmap(bitmap,null,RectF(-radius,-radius,radius,radius),paint)
    if (route == null) return
    val now = route.progress(total)
    val path = Path()
    var pen = false
    var from = route.origin.at
    fun arc(to: Point) {
        val steps = ceil(from.angle(to)*100).toInt().coerceAtLeast(1)
        for (i in 0..steps) {
            val p = view.project(from.toward(to,i.toDouble()/steps),radius)
            if (p != null) {
                if (pen) path.lineTo(p.x,p.y) else path.moveTo(p.x,p.y)
            }
            pen = p != null
        }
        from = to
    }
    for (i in 1..(if (now.laps > 0) route.stops.lastIndex else now.index)) arc(route.stops[i].at)
    if (now.laps == 0L) arc(now.position)
    paint.style = Paint.Style.STROKE
    paint.strokeCap = Paint.Cap.ROUND
    paint.strokeJoin = Paint.Join.ROUND
    for ((w,color) in listOf(8f to 0x24c6f135,4f to 0x55c6f135,1.7f to LIME)) {
        paint.color = color
        paint.strokeWidth = w*unit
        drawPath(path,paint)
    }
    paint.style = Paint.Style.FILL
    markers(route,total).forEachIndexed { i,city ->
        val p = view.project(city.at,radius) ?: return@forEachIndexed
        paint.color = if (i==0) -1 else LIME
        drawCircle(p.x,p.y,(if (i==0) 6f else 2.4f)*unit,paint)
    }
    view.project(now.position,radius)?.let { p ->
        glow(p.x,p.y,15*unit,0xaac6f135.toInt())
        paint.color = NIGHT
        drawCircle(p.x,p.y,5*unit,paint)
        paint.color = LIME
        drawCircle(p.x,p.y,3.6f*unit,paint)
    }
}
