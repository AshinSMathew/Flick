package `in`.ashinsabu.flick.journey

import java.io.DataInputStream
import java.io.InputStream
import java.util.PriorityQueue
import java.util.zip.GZIPInputStream
import kotlin.math.*

// Natural Earth 1:50m country outlines and 1:10m roads, grouped by country.
// Coordinates are delta encoded in 1/10000 degree units. No ferry routes.
internal class MapLine(val type: Int, val points: List<Point>) {
    val north = points.maxOf { it.lat }
    val south = points.minOf { it.lat }
    val west = points.minOf { it.lon }
    val east = points.maxOf { it.lon }
}

// Zigzag varints keep short signed coordinate deltas compact.
private fun DataInputStream.coordinateDelta(): Int {
    var result = 0
    for (shift in 0..28 step 7) {
        val next = readUnsignedByte()
        result = result or ((next and 127) shl shift)
        if (next < 128) return (result ushr 1) xor -(result and 1)
    }
    throw java.io.IOException("Invalid map coordinate")
}

internal fun readRegion(stream: InputStream, country: String): List<MapLine> =
    DataInputStream(stream.buffered()).use { input ->
        while (input.available() > 0) {
            val key = input.readUTF()
            val size = input.readInt()
            if (country != key) {
                if (input.skipBytes(size) != size) break
                continue
            }
            val bytes = ByteArray(size)
            input.readFully(bytes)
            return@use DataInputStream(GZIPInputStream(bytes.inputStream()).buffered()).use { data ->
                buildList {
                    while (true) {
                        val kind = data.read()
                        if (kind < 0) break
                        var lat = 0
                        var lon = 0
                        add(MapLine(kind, List(data.readUnsignedShort()) {
                            lat += data.coordinateDelta()
                            lon += data.coordinateDelta()
                            Point(lat / 10000.0, lon / 10000.0)
                        }))
                    }
                }
            }
        }
        emptyList()
    }

internal fun Point.directionTo(other: Point): String {
    val p = Math.toRadians(lat)
    val q = Math.toRadians(other.lat)
    val dl = Math.toRadians(other.lon - lon)
    val degrees = Math.toDegrees(atan2(sin(dl)*cos(q), cos(p)*sin(q)-sin(p)*cos(q)*cos(dl)))
    return listOf("north","northeast","east","southeast","south","southwest","west","northwest")[
        ((degrees + 382.5) % 360 / 45).toInt()]
}

internal fun Point.nearest(cities: List<City>): City = cities.minBy { angle(it.at) }

// Only used when planning a new route. A* follows connected road vertices and
// joins the city centres to their nearest vertices. Distances include the joins.
internal class Roads(lines: List<MapLine>) {
    private val links = HashMap<Point, MutableList<Point>>()
    init {
        for (line in lines) if (line.type > 0) {
            for (i in 1 until line.points.size) {
                val a = line.points[i-1]
                val b = line.points[i]
                links.getOrPut(a) { mutableListOf() }.add(b)
                links.getOrPut(b) { mutableListOf() }.add(a)
            }
        }
    }

    private data class Step(val point: Point, val cost: Long, val estimate: Long)
    private val snapped = mutableMapOf<Point,Point>()
    private fun snap(city: Point) = snapped.getOrPut(city) { links.keys.minBy { city.angle(it) } }

    fun between(a: Point, b: Point): List<Point> {
        val direct = listOf(a,b)
        if (links.isEmpty()) return direct
        val start = snap(a)
        val end = snap(b)
        val maxJoin = min(18*KM, a.distance(b)/3)
        if (start == end || start.distance(a) > maxJoin || end.distance(b) > maxJoin) return direct
        val queue = PriorityQueue(compareBy<Step> { it.estimate }.thenBy { it.cost })
        val best = mutableMapOf(start to 0L)
        val parent = mutableMapOf<Point, Point>()
        val limit = a.distance(b)*2
        queue.add(Step(start,0L,0L))
        while (queue.isNotEmpty()) {
            val (p, cost) = queue.remove()
            if (best[p] != cost) continue
            if (p == end) {
                val path = generateSequence(end) { parent[it] }.toList().asReversed()
                return (listOf(a) + path + b).distinct()
            }
            for (next in links.getValue(p)) {
                val d = cost + p.distance(next)
                if (d >= (best[next] ?: Long.MAX_VALUE)) continue
                val estimate = d + next.distance(end)
                if (estimate > limit) continue
                best[next] = d
                parent[next] = p
                queue.add(Step(next,d,estimate))
            }
        }
        return direct
    }
}
