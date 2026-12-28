package `in`.ashinsabu.flick.journey

import org.json.JSONObject
import java.io.*
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlin.math.*

// Each immutable leg is compressed once. DataStore commits it with its discovery log.
internal class RoadLeg(val target: City, val points: List<Point>, val names: Map<Int,String>) {
    init {
        require(points.size in 2..100000 && 0 in names && names.keys.all { it in 0 until points.lastIndex })
    }
    val encoded by lazy {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(GZIPOutputStream(bytes)).use { out ->
            out.writeUTF(target.encode())
            out.writeInt(points.size)
            for (pt in points) {
                out.writeInt((pt.lat*1e6).roundToInt())
                out.writeInt((pt.lon*1e6).roundToInt())
            }
            out.writeInt(names.size)
            for ((i,name) in names) {
                out.writeInt(i)
                out.writeUTF(name)
            }
        }
        Base64.getEncoder().encodeToString(bytes.toByteArray())
    }
    companion object {
        fun decode(line: String): RoadLeg {
            val bytes = ByteArrayInputStream(Base64.getDecoder().decode(line))
            return DataInputStream(GZIPInputStream(bytes)).use { input ->
                val city = City.parse(input.readUTF())
                val count = input.readInt().also { require(it in 2..100000) }
                val points = List(count) { Point(input.readInt()/1e6,input.readInt()/1e6) }
                val names = buildMap {
                    repeat(input.readInt().also { require(it in 1 until count) }) {
                        put(input.readInt(),input.readUTF())
                    }
                }
                require(input.read() == -1)
                RoadLeg(city,points,names)
            }
        }
    }
}

internal fun decodeRoad(json: JSONObject, path: Route, target: City): RoadLeg? {
    if (json.optString("code") in setOf("NoRoute","NoSegment")) return null
    require(json.getString("code") == "Ok")
    val route = json.getJSONArray("routes").getJSONObject(0)
    val legs = route.getJSONArray("legs")
    require(legs.length() == 1)
    val steps = legs.getJSONObject(0).getJSONArray("steps")
    val points = ArrayList<Point>()
    val names = linkedMapOf<Int,String>()
    var length = 0L
    for (i in 0 until steps.length()) {
        val step = steps.getJSONObject(i)
        if (step.getString("mode") != "driving" || step.optJSONObject("maneuver")?.optString("modifier") == "uturn") return null
        val coords = step.getJSONObject("geometry").getJSONArray("coordinates")
        val start = points.lastIndex.coerceAtLeast(0)
        require(coords.length() >= 2)
        for (j in 0 until coords.length()) {
            val pair = coords.getJSONArray(j)
            val point = Point(pair.getDouble(1),pair.getDouble(0))
            val prev = points.lastOrNull()
            if (j == 0 && prev != null) require(point == prev)
            if (prev == point) continue
            if (prev != null) length += prev.roadDistance(point)
            points.add(point)
        }
        if (points.lastIndex > start) names[start] = step.optString("ref").ifBlank { step.optString("name") }
    }
    if (points.size < 2 || length < KM/2 || length > 3*path.end.distance(target.at)) return null
    val metres = length/1e6
    require(abs(metres-route.getDouble("distance")) <= max(5.0,metres*.02))
    if (path.points.isEmpty()) {
        if (path.origin.at.distance(points.first()) > 750_000_000L) return null
    } else {
        // OSRM reprojects a rounded snap on the next request. Canonicalize one
        // microdegree per axis without inserting an artificial connector.
        val snap = points.first()
        if (abs(snap.lat-path.end.lat) > .000001001 ||
            abs((snap.lon-path.end.lon+180).mod(360.0)-180) > .000001001) return null
        points[0] = path.end
        val past = path.points.takeLast(2000).toHashSet()
        if (points.drop(1).take(100).any { it in past }) return null
    }
    if (points.last().distance(target.at) > KM) return null
    return RoadLeg(target,points,names)
}

internal class RoadRouter(private val base: String) {
    fun fetch(path: Route, target: City): RoadLeg? {
        require(base.startsWith("https://"))
        fun Point.pair() = java.lang.String.format(java.util.Locale.ROOT,"%.6f,%.6f",lon,lat)
        val continuation = path.points.isNotEmpty()
        val snap = if (continuation) "2" else "750"
        val bearing = if (continuation) "&bearings=${path.heading(path.length).roundToInt()%360},85;" else ""
        val url = URL("$base/route/v1/driving/${path.end.pair()};${target.at.pair()}" +
            "?steps=true&overview=false&geometries=geojson&generate_hints=false&radiuses=$snap;1000$bearing")
        val http = url.openConnection() as HttpURLConnection
        try {
            http.instanceFollowRedirects = false
            http.connectTimeout = 8000
            http.readTimeout = 15000
            http.useCaches = false
            http.setRequestProperty("User-Agent","FlickAndroid/ScrollJourney")
            val stream = when (http.responseCode) {
                200 -> http.inputStream
                400 -> http.errorStream ?: throw IOException()
                else -> throw IOException()
            }
            val body = stream.bufferedReader().use { input ->
                val buf = CharArray(8192)
                buildString {
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        if (length+n > 6_000_000) throw IOException()
                        append(buf,0,n)
                    }
                }
            }
            return decodeRoad(JSONObject(body),path,target)
        } finally { http.disconnect() }
    }
}
