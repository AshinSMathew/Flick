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
    val lines = points.zipWithNext(::arcLines).flatten()
    if (lines.isEmpty()) return EMPTY_GEO
    return geoFeature("MultiLineString",lines.joinToString(",", "[","]") { segment ->
        segment.joinToString(",","[","]") { it.coordinate() }
    })
}

internal fun followZoom(total: Long) = (16.2 - 1.8*log10(1+total.toDouble()/KM)).coerceAtLeast(10.8)
