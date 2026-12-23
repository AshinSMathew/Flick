package `in`.ashinsabu.flick.journey

import java.text.Normalizer
import kotlin.math.*

internal const val KM = 1_000_000_000L // micrometres
private const val RADIUS = 6371.0088

internal data class Point(val lat: Double, val lon: Double) {
    init { require(lat in -90.0..90.0 && lon in -180.0..180.0) }

    fun angle(other: Point): Double {
        val a = Math.toRadians(lat)
        val b = Math.toRadians(other.lat)
        val h = sin((b-a)/2).pow(2) + cos(a)*cos(b)*sin(Math.toRadians(other.lon-lon)/2).pow(2)
        return 2 * asin(sqrt(h.coerceIn(0.0, 1.0)))
    }

    fun distance(other: Point) = (angle(other) * RADIUS * KM).roundToLong()

    // Slerp in Cartesian space keeps the short arc across the date line.
    fun toward(other: Point, fraction: Double): Point {
        if (fraction <= 0.0) return this
        if (fraction >= 1.0) return other
        val d = angle(other)
        if (d < 1e-12) return this
        if (PI - d < 1e-8) {
            val mid = Point(0.0, (lon + 450) % 360 - 180)
            return if (fraction <= .5) toward(mid, fraction*2) else mid.toward(other, fraction*2-1)
        }
        val a = sin((1-fraction)*d)
        val b = sin(fraction*d)
        val p = Math.toRadians(lat)
        val q = Math.toRadians(other.lat)
        val u = Math.toRadians(lon)
        val v = Math.toRadians(other.lon)
        val x = a*cos(p)*cos(u) + b*cos(q)*cos(v)
        val y = a*cos(p)*sin(u) + b*cos(q)*sin(v)
        return Point(Math.toDegrees(atan2(a*sin(p)+b*sin(q), hypot(x,y))), Math.toDegrees(atan2(y,x)))
    }
}

internal data class City(val name: String, val country: String, val region: String,
                         val continent: String, val at: Point, val population: Int) {
    val label get() = listOf(name, region, country).filter(String::isNotBlank).distinct().joinToString(", ")
    fun encode() = listOf(name,country,region,continent,at.lat,at.lon,population).joinToString("\t")
    companion object {
        fun parse(line: String): City {
            val f = line.split('\t')
            return City(f[0],f[1],f[2],f[3],Point(f[4].toDouble(),f[5].toDouble()),f[6].toInt())
        }
    }
}

private val punctuation = Regex("[^\\p{L}\\p{N}]+")
private val accents = Regex("\\p{M}+")
internal fun String.searchKey() = Normalizer.normalize(lowercase(), Normalizer.Form.NFD)
    .replace(accents, "")
    .replace("\u00df","ss").replace('\u0142','l').replace('\u00f8','o').replace('\u0111','d')
    .replace("\u00e6","ae").replace("\u0153","oe").replace(punctuation," ").trim()

internal data class Progress(val position: Point, val covered: Long, val remaining: Long, val vertex: Int) {
    val arrived get() = remaining == 0L
}

internal class Route(val start: City, val end: City, val path: List<Point>, val byRoad: Boolean,
                     val baseline: Long, val notified: Boolean = false) {
    private val offsets = path.zipWithNext { a,b -> a.distance(b) }.runningFold(0L, Long::plus)
    val length = offsets.last()

    init {
        require(baseline >= 0 && start.at != end.at && length > 0)
        require(path.first() == start.at && path.last() == end.at)
        require(offsets.zipWithNext().all { (a,b) -> a < b })
    }

    fun progress(lifetime: Long): Progress {
        val covered = (lifetime.coerceAtLeast(baseline) - baseline).coerceAtMost(length)
        if (covered == length) return Progress(end.at, length, 0, path.lastIndex)
        val i = offsets.binarySearch(covered).let { if (it >= 0) it else -it-2 }
        val fraction = (covered-offsets[i]).toDouble() / (offsets[i+1]-offsets[i])
        return Progress(path[i].toward(path[i+1], fraction), covered, length-covered, i)
    }

    fun shouldNotify(lifetime: Long) = !notified && progress(lifetime).arrived

    fun encode(from: Long = baseline, sent: Boolean = notified) = listOf(
        start.encode(), end.encode(), "#trip1", from, byRoad, sent,
        path.joinToString(";") { it.lat.toString()+","+it.lon }
    ).joinToString("\n")

    companion object {
        // Previous loop formats also kept the selected city on the first line.
        fun origin(value: String) = runCatching { City.parse(value.substringBefore('\n')) }.getOrNull()

        fun decode(value: String): Route? = runCatching {
            val rows = value.split('\n',limit=7)
            require(rows.size == 7 && rows[2] == "#trip1")
            val points = rows[6].split(';').map { pair ->
                Point(pair.substringBefore(',').toDouble(),pair.substringAfter(',').toDouble())
            }
            Route(City.parse(rows[0]), City.parse(rows[1]), points, rows[4].toBooleanStrict(),
                rows[3].toLong(), rows[5].toBooleanStrict())
        }.getOrNull()

        fun plan(start: City, end: City, lines: List<MapLine>): Route {
            require(start.at != end.at)
            val roads = if (start.country == end.country) Roads(lines).between(start.at,end.at) else emptyList()
            if (roads.size > 2) return Route(start,end,roads,true,0)
            // Densify the short great-circle arc for the projected map.
            val steps = ceil(start.at.distance(end.at)/(25.0*KM)).toInt().coerceAtLeast(1)
            return Route(start,end,(0..steps).map { start.at.toward(end.at,it.toDouble()/steps) },false,0)
        }
    }
}
