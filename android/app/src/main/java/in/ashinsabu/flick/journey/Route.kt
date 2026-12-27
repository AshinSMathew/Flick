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
                         val continent: String, val at: Point, val population: Int, val capital: Boolean = false, val kind: String = "") {
    val label get() = listOf(name, region, country).filter(String::isNotBlank).distinct().joinToString(", ")
    fun encode() = listOf(name,country,region,continent,at.lat,at.lon,population,capital,kind).joinToString("\t")
    companion object {
        fun parse(line: String): City {
            val f = line.split('\t')
            require(f[0].isNotBlank() && f[1].isNotBlank())
            return City(f[0],f[1],f[2],f[3],Point(f[4].toDouble(),f[5].toDouble()),f[6].toInt(),f.getOrNull(7)=="true",f.getOrNull(8).orEmpty())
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

internal data class Moment(val position: Point, val index: Int, val laps: Long, val along: Long)

internal class Route(val stops: List<City>, val seed: Long = stops.first().at.hashCode().toLong()) {
    val origin = stops.first()
    val offsets = stops.zipWithNext { a,b -> a.at.distance(b.at).also { require(it > 0) } }
        .runningFold(0L, Long::plus)
    val length = offsets.last()
    val closed = stops.size > 2 && stops.last().at == origin.at

    fun progress(total: Long): Moment {
        val laps = if (closed) total / length else 0
        val d = if (closed) total % length else total.coerceAtMost(length)
        val i = offsets.binarySearch(d).let { if (it >= 0) it else -it-2 }
        val along = d-offsets[i]
        val here = if (along == 0L) stops[i].at else stops[i].at.toward(stops[i+1].at,
            along.toDouble()/(offsets[i+1]-offsets[i]))
        return Moment(here, i, laps, along)
    }

    fun visited(now: Moment) = stops.take(if (now.laps > 0) stops.lastIndex else now.index+1)

    fun location(now: Moment): String {
        val last = stops[now.index]
        val next = stops.getOrNull(now.index+1)
        val left = next?.let { offsets[now.index+1]-offsets[now.index]-now.along } ?: Long.MAX_VALUE
        return when {
            now.along == 0L -> "In ${last.name}, ${last.country}"
            now.along <= minOf(last.radius, left) -> "Near ${last.name}, ${last.country}"
            next != null && left <= next.radius -> "Approaching ${next.name}, ${next.country}"
            next != null -> "Between ${last.name} and ${next.name}"
            else -> "Near ${last.name}"
        }
    }

    fun message(now: Moment, total: Long) = when {
        total == 0L -> "Your virtual journey begins in ${origin.name}."
        total >= 40075.017 * KM -> "Around Earth’s equator and then some."
        now.index > 0 && now.along < KM -> "Your thumb has virtually reached ${stops[now.index].name}."
        visited(now).any { it.country != origin.country } -> "Your thumb might need a passport."
        now.index > 1 -> "No flights. No fuel. Just scrolling."
        now.index == 1 -> "Your thumb made it past ${stops[1].name}."
        total >= KM -> "All that distance without leaving your seat."
        else -> "One thumb. Quite a journey."
    }

    fun encode() = stops.joinToString("\n", prefix = "#earth1\n", postfix = "\n#seed $seed") { it.encode() }

    companion object {
        fun origin(raw: String) = runCatching {
            City.parse(raw.removePrefix("#earth1\n").substringBefore('\n'))
        }.getOrNull()

        fun decode(raw: String) = runCatching {
            require(raw.startsWith("#earth1\n"))
            val cities = raw.lineSequence().drop(1).takeWhile { !it.startsWith("#") }.map(City::parse).toList()
            val seed = raw.substringAfter("\n#seed ","").substringBefore('\n').toLongOrNull()
            if (seed == null) Route(cities) else Route(cities,seed)
        }.getOrNull()
    }
}

// Keep the current leg and one additional leg ahead of the marker.
internal fun Route.extend(total: Long, index: PlaceIndex): Route {
    if (closed || (stops.size >= 3 && total < offsets[stops.lastIndex-1])) return this
    val path = stops.toMutableList()
    var distance = length
    var ahead = distance > total
    while (true) {
        val last = path.last()
        // Close a long expedition on a real great-circle leg. Reuse the circuit for
        // extreme totals, retaining the lap count without unbounded storage.
        val next = if (path.size >= 128) origin else choose(path, index, seed)
        distance += last.at.distance(next.at)
        path.add(next)
        if (next == origin || ahead) break
        ahead = distance > total
    }
    return Route(path,seed)
}

private fun choose(path: List<City>, index: PlaceIndex, seed: Long): City {
    val last = path.last()
    val target = when (path.size) {
        in 1..4 -> 1.8 + .6 * path.size
        in 5..9 -> 7.0
        in 10..16 -> 23.0
        in 17..23 -> 80.0
        in 24..30 -> 240.0
        in 31..40 -> 620.0
        in 41..50 -> 1100.0
        else -> 2200.0
    }
    val heading = path.getOrNull(path.lastIndex-1)?.let { last.at.bearing(it.at)+PI }
    val visited = path.mapTo(hashSetOf()) { it.at }
    val countries = path.mapTo(hashSetOf()) { it.country }
    val random = java.util.Random((seed * -7046029254386353131L) xor path.size.toLong())
    fun rank(candidates: List<City>) = candidates.asSequence()
        .filter { it.at !in visited && it.label != last.label }
        .map { it to last.at.distance(it.at).toDouble()/KM }
        .filter { (_,km) -> km >= target*.2 }
        .map { (city,km) ->
            val turn = if (heading == null) 0.0 else 1-cos(last.at.bearing(city.at)-heading)
            val importance = ln(1.0+city.population.coerceAtLeast(0)/100000.0)
            val discovery = if (city.country !in countries && path.size >= 10) .48 else 0.0
            val local = if (target < 10 && city.category in listOf("Neighbourhood","Village","Locality")) .25 else 0.0
            val weight = if (target < 25) .04 else .22
            city to (1.6*abs(ln(km/target)) + 1.65*turn - weight*importance -
                (if (city.capital) weight else 0.0) - discovery - local)
        }.sortedBy { it.second }.take(5).toList().let { ranked ->
            val best = ranked.firstOrNull()?.second ?: return@let null
            val pool = ranked.takeWhile { it.second <= best+1.25 }
            val weights = pool.map { exp((best-it.second)*1.3) }
            var ticket = random.nextDouble()*weights.sum()
            val pick = weights.indices.firstOrNull { ticket -= weights[it]; ticket <= 0 } ?: 0
            pool[pick].first
        }
    if (target < 1000) {
        for (km in listOf(max(12.0,target*3), max(80.0,target*6), 650.0).distinct()) {
            rank(index.nearby(last.at,km))?.let { return it }
        }
    }
    return requireNotNull(rank(index.hubs))
}
