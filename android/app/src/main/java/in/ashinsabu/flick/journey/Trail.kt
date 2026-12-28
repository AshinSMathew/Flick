package `in`.ashinsabu.flick.journey

import kotlin.math.*

// Split at the antimeridian before sending geometry to Web Mercator tiles.
internal fun arcLines(a: Point, b: Point): List<List<Point>> {
    if (a == b) return emptyList()
    val steps = ceil(a.angle(b)*180).toInt().coerceAtLeast(1)
    val lines = mutableListOf(mutableListOf(a))
    for (i in 1..steps) {
        val next = a.toward(b,i.toDouble()/steps)
        val last = lines.last().last()
        if (abs(next.lon-last.lon) > 180) {
            val edge = if (last.lon > 0) 180.0 else -180.0
            var low = 0.0
            var high = 1.0
            repeat(32) {
                val mid = (low+high)/2
                if (last.toward(next,mid).lon*edge >= 0) low = mid else high = mid
            }
            val lat = last.toward(next,low).lat
            lines.last().add(Point(lat,edge))
            lines.add(mutableListOf(Point(lat,-edge)))
        }
        lines.last().add(next)
    }
    return lines
}

internal fun Point.coordinate() = "[$lon,${lat.coerceIn(-85.05112878,85.05112878)}]"

internal fun geoFeature(type: String, coords: String) =
    """{"type":"Feature","properties":{},"geometry":{"type":"$type","coordinates":$coords}}"""

internal const val EMPTY_GEO = """{"type":"FeatureCollection","features":[]}"""

internal fun lineData(points: List<Point>): String {
    if (points.size < 2) return EMPTY_GEO
    val segments = mutableListOf(mutableListOf(points.first()))
    for (i in 1 until points.size) {
        val a = points[i-1]
        val b = points[i]
        if (abs(a.lon-b.lon) > 180) {
            val split = arcLines(a,b)
            segments.last().add(split.first().last())
            segments.add(mutableListOf(split.last().first()))
        }
        segments.last().add(b)
    }
    return geoFeature("MultiLineString",segments.joinToString(",", "[","]") { segment ->
        segment.joinToString(",","[","]") { it.coordinate() }
    })
}

internal fun followZoom(total: Long) = (16.7 - 1.2*log10(1+total/45_000_000.0)).coerceAtLeast(15.0)
