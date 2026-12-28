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
                         val continent: String, val at: Point, val population: Int, val capital: Boolean = false, val kind: String = "",
                         val countryCode: String = "") {
    val label get() = listOf(name, region, country).filter(String::isNotBlank).distinct().joinToString(", ")
    fun encode() = listOf(name,country,region,continent,at.lat,at.lon,population,capital,kind,countryCode).joinToString("\t")
    companion object {
        fun parse(line: String): City {
            val f = line.split('\t')
            require(f[0].isNotBlank() && f[1].isNotBlank())
            return City(f[0],f[1],f[2],f[3],Point(f[4].toDouble(),f[5].toDouble()),f[6].toInt(),f.getOrNull(7)=="true",f.getOrNull(8).orEmpty(),f.getOrNull(9).orEmpty())
        }
    }
}

private val punctuation = Regex("[^\\p{L}\\p{N}]+")
private val accents = Regex("\\p{M}+")
internal fun String.searchKey() = Normalizer.normalize(lowercase(), Normalizer.Form.NFD)
    .replace(accents, "")
    .replace("\u00df","ss").replace('\u0142','l').replace('\u00f8','o').replace('\u0111','d')
    .replace("\u00e6","ae").replace("\u0153","oe").replace(punctuation," ").trim()


internal fun Point.bearing(to: Point): Double {
    val p = Math.toRadians(lat)
    val q = Math.toRadians(to.lat)
    val d = Math.toRadians(to.lon - lon)
    return atan2(sin(d)*cos(q), cos(p)*sin(q)-sin(p)*cos(q)*cos(d))
}

// Integrate the WGS84 local metric over each small road edge. OSRM measures
// ellipsoidal lengths. A mean-radius sphere introduces systematic drift.
internal fun Point.roadDistance(to: Point, depth: Int = 0): Long {
    val lat = Math.toRadians((this.lat + to.lat)*.5)
    val dy = Math.toRadians(to.lat-this.lat)
    val dx = Math.toRadians((to.lon-lon+180).mod(360.0)-180)*cos(lat)
    if (depth < 16 && (hypot(dx,dy) > .00016 || (abs(to.lon-lon) in 1.0..359.0 && abs(lat) > 1.5))) {
        val mid = toward(to,.5)
        if (mid != this && mid != to) return roadDistance(mid,depth+1) + mid.roadDistance(to,depth+1)
    }
    val e2 = 0.0066943799901413165
    val q = 1.0-e2*sin(lat).pow(2)
    val primeVertical = 6378137.0/sqrt(q)
    return (hypot(dx,dy*(1-e2)/q)*primeVertical*1e6).roundToLong()
}

internal data class Moment(val position: Point, val index: Int, val along: Long)

internal class Route(val origin: City, val seed: Long, val legs: List<RoadLeg> = emptyList()) {
    val stops = listOf(origin) + legs.map { it.target }
    val points = buildList {
        for (leg in legs) {
            if (isNotEmpty()) require(last() == leg.points.first())
            addAll(if (isEmpty()) leg.points else leg.points.subList(1,leg.points.size))
        }
    }
    val offsets = LongArray(points.size).apply {
        for (i in 1 until size) {
            val d = points[i-1].roadDistance(points[i])
            require(d > 0L)
            this[i] = Math.addExact(this[i-1],d)
        }
    }
    val length = offsets.lastOrNull() ?: 0L
    val end get() = points.lastOrNull() ?: origin.at
    private val ends = legs.runningFold(0) { i, leg -> i + leg.points.lastIndex }
    private val names = java.util.TreeMap<Int,String>().apply {
        legs.forEachIndexed { i, leg -> leg.names.forEach { (j,name) -> put(ends[i]+j,name) } }
    }

    fun progress(total: Long): Moment {
        require(points.isNotEmpty())
        val d = total.coerceIn(0,length)
        val i = offsets.binarySearch(d).let { if (it >= 0) it else -it-2 }
        val along = d-offsets[i]
        val here = if (along == 0L) points[i] else points[i].toward(points[i+1],
            along.toDouble()/(offsets[i+1]-offsets[i]))
        return Moment(here, i, along)
    }

    fun road(now: Moment) = names.floorEntry(now.index)?.value?.takeIf { it.isNotBlank() }

    // A short distance window smooths noisy OSM vertices and wraps naturally at north.
    fun heading(d: Long, metres: Long = 8): Double {
        val a = progress(d - metres*250_000).position
        val b = progress(d + metres*750_000).position
        return Math.toDegrees(a.bearing(b)).mod(360.0)
    }

    fun location(now: Moment): String {
        val gap = origin.at.distance(now.position)
        return if (gap <= origin.radius) "Near " + origin.label
            else "${`in`.ashinsabu.flick.formatDistance(gap)} from ${origin.name} as the crow flies"
    }

    fun message(now: Moment, total: Long) = when {
        total == 0L -> "Your virtual journey begins in ${origin.name}."
        total >= 40075.017 * KM -> "Around Earth’s equator and then some."
        now.index >= ends[1] -> "No flights. No fuel. Just scrolling."
        total >= KM -> "All that distance without leaving your seat."
        else -> "One thumb. Quite a journey."
    }

    fun encode() = buildString {
        append("#roads1\n").append(origin.encode()).append("\n#seed ").append(seed)
        for (leg in legs) append("\n").append(leg.encoded)
    }

    companion object {
        fun origin(raw: String) = runCatching {
            val rows = raw.lineSequence().iterator()
            val first = rows.next()
            City.parse(if (first == "#earth1" || first == "#roads1") rows.next() else first)
        }.getOrNull()

        fun decode(raw: String) = runCatching {
            require(raw.startsWith("#roads1\n"))
            val rows = raw.lineSequence().drop(1).iterator()
            val start = City.parse(rows.next())
            val seed = rows.next().removePrefix("#seed ").toLong()
            Route(start,seed,rows.asSequence().takeWhile { !it.startsWith("#") }.map(RoadLeg::decode).toList())
        }.getOrNull()
    }
}

// Choose towns as routing requests only. Their centres never become polyline vertices.
internal fun Route.candidates(index: PlaceIndex): List<City> {
    val target = when (legs.size) {
        0 -> 16.0
        in 1..3 -> 32.0
        in 4..9 -> 70.0
        else -> 145.0
    }
    val direction = if (legs.isEmpty()) null else progress((length - 5*KM).coerceAtLeast(0)).position.bearing(end)
    val visited = stops.mapTo(hashSetOf()) { it.id }
    val random = java.util.Random(seed xor (stops.size * -7046029254386353131L))
    val pool = linkedSetOf<City>()
    for (radius in listOf(target*1.8, target*4, 650.0)) {
        pool.addAll(index.nearby(end,radius))
        if (pool.size >= 16) break
    }
    return pool.filter { it.id !in visited && end.distance(it.at) > target*.25*KM }
        .sortedByWithSeed { city ->
            val turn = direction?.let { 1-cos(end.bearing(city.at)-it) } ?: 0.0
            val scale = abs(ln(end.distance(city.at)/(target*KM)))
            val significance = ln(1+city.population.coerceAtLeast(0)/50000.0)
            2*scale + 2.4*turn - (if (legs.size < 4) .08 else .22)*significance + random.nextDouble()
        }
}

private fun List<City>.sortedByWithSeed(score: (City)->Double) =
    map { it to score(it) }.sortedBy { it.second }.map { it.first }
