package `in`.ashinsabu.flick.journey

import kotlin.math.*

internal val City.category get() = when {
    kind == "city" -> "City"
    kind == "town" -> "Town"
    kind == "village" || kind == "hamlet" -> "Village"
    kind == "suburb" || kind == "neighbourhood" -> "Neighbourhood"
    kind == "N" -> "Neighbourhood"
    kind == "L" || population == 0 && !capital -> "Locality"
    capital -> "Capital"
    population >= 100000 -> "City"
    kind == "A" -> "Municipality"
    population >= 5000 -> "Town"
    else -> "Village"
}

// Proximity uses place centres, not municipal polygons.
internal val City.radius get() = when (category) {
    "Neighbourhood", "Village", "Locality" -> 450_000_000L
    "Town", "Municipality" -> KM
    else -> 3*KM
}

internal val City.id get() = "${at.lat},${at.lon}"
internal data class Discovery(val city: City, val distance: Long, val near: Boolean,
                              val time: Long = 0, val status: String = "pending") {
    val key get() = city.id + "/" + distance
    val description get() = (if (near) "Passed near " else "Virtually reached ") + city.name
    fun encode() = "$distance\t$near\t$time\t$status\t" + city.encode()
    companion object {
        fun parse(row: String): Discovery {
            val f = row.split('\t',limit=5)
            return Discovery(City.parse(f[4]),f[0].toLong(),f[1].toBooleanStrict(),f[2].toLong(),f[3])
        }
    }
}

// Orthogonal projection onto the finite great-circle arc. The nearest approach
// occurs at a particular distance even if an entire segment arrives in one batch.
internal fun approach(a: Point, b: Point, city: City, offset: Long): Discovery? {
    val d = a.angle(city.at)
    val delta = a.bearing(city.at)-a.bearing(b)
    val along = atan2(sin(d)*cos(delta),cos(d))
    val length = a.angle(b)
    if (along <= 0 || along >= length) return null
    val nearest = a.toward(b,along/length)
    val gap = nearest.distance(city.at)
    if (gap > city.radius) return null
    return Discovery(city, offset + a.roadDistance(nearest), gap > 0L)
}

// Inspect short road sections once at download time. Include endpoints because
// the closest point often falls exactly on a bend or junction.
internal fun Route.discover(first: Int, index: PlaceIndex): List<Discovery> {
    val best = mutableMapOf<String,Pair<Long,Discovery>>()
    var start = first
    while (start < points.lastIndex) {
        var end = start+1
        while (end < points.lastIndex && offsets[end+1]-offsets[start] < 8*KM) end++
        val half = (offsets[end]-offsets[start])/2
        val mid = progress(offsets[start]+half).position
        for (city in index.nearby(mid,half.toDouble()/KM+3.1)) {
            if (city.at == origin.at || mid.distance(city.at) > half+city.radius) continue
            for (i in start until end) {
                val a = points[i]
                val b = points[i+1]
                val da = a.distance(city.at)
                val db = b.distance(city.at)
                if (min(da,db) > city.radius + offsets[i+1]-offsets[i]) continue
                val d = approach(a,b,city,offsets[i])?.distance ?: if (da < db) offsets[i] else offsets[i+1]
                val gap = progress(d).position.distance(city.at)
                if (gap <= city.radius && gap < (best[city.id]?.first ?: Long.MAX_VALUE))
                    best[city.id] = gap to Discovery(city,d,gap != 0L)
            }
        }
        start = end
    }
    return best.values.map { it.second }.sortedBy { it.distance }
}

internal data class Limits(val day: String = "", val count: Int = 0, val last: Long = 0) {
    fun today(date: String) = if (date == day) count else 0
    fun allows(date: String, now: Long, maximum: Int) =
        today(date) < maximum && (last == 0L || now-last >= 4*60*60*1000L)
}

internal data class Journal(val route: Route, val entries: List<Discovery>, val limits: Limits = Limits(),
                            val legacy: List<Discovery> = emptyList()) {
    val due = entries.firstOrNull { it.status == "pending" }?.distance ?: Long.MAX_VALUE
    fun encode() = route.encode() + "\n#log ${limits.day}|${limits.count}|${limits.last}\n" +
        entries.joinToString("\n") { it.encode() } + "\n#legacy\n" + legacy.joinToString("\n") { it.encode() }

    fun append(leg: RoadLeg, index: PlaceIndex, silentThrough: Long): Journal {
        val path = Route(route.origin,route.seed,route.legs+leg)
        val known = entries.mapTo(hashSetOf()) { it.city.id }
        val prior = legacy.mapTo(hashSetOf()) { it.city.id }
        val fresh = path.discover(route.points.lastIndex.coerceAtLeast(0),index)
            .filter { it.distance > 0 && known.add(it.city.id) }
            .map {
                if (it.distance <= silentThrough || it.city.id in prior) it.copy(status="historical") else it
            }
        return copy(route=path,entries=entries+fresh)
    }

    fun reserve(total: Long, now: Long, date: String, allowed: Boolean, maximum: Int): Pair<Journal,List<Discovery>> {
        val arrived = entries.filter { it.distance <= total && it.status == "pending" }
        if (arrived.isEmpty()) return this to emptyList()
        val notify = allowed && limits.allows(date,now,maximum)
        val updated = entries.map {
            if (it.status == "pending" && it.distance <= total)
                it.copy(time=now,status=if (notify) "reserved" else "silent") else it
        }
        val cap = if (notify) Limits(date,limits.today(date)+1,now) else limits
        return copy(entries=updated,limits=cap) to if (notify) arrived else emptyList()
    }

    companion object {
        fun parse(raw: String, route: Route): Journal? = runCatching {
            val log = raw.substringAfter("\n#log ","")
            val rows = log.substringBefore("\n#legacy\n").lineSequence()
            val f = rows.first().split('|')
            val limits = Limits(f[0],f[1].toInt(),f[2].toLong())
            val old = log.substringAfter("\n#legacy\n","").lineSequence()
            Journal(route,rows.drop(1).filter { it.isNotBlank() }.map(Discovery::parse).toList(),limits,
                old.filter { it.isNotBlank() }.map(Discovery::parse).toList())
        }.getOrNull()

        fun restore(raw: String, city: City): Journal {
            if (raw.startsWith("#roads1\n")) {
                val path = requireNotNull(Route.decode(raw))
                // Earlier onboarding builds saved the origin and seed without a journal.
                if (path.legs.isEmpty() && raw.trimEnd() == path.encode().trimEnd())
                    return Journal(path, emptyList())
                return requireNotNull(parse(raw,path))
            }
            val seed = raw.substringAfter("\n#seed ","").substringBefore('\n').toLongOrNull()
                ?: kotlin.random.Random.nextLong()
            val route = Route(city,seed)
            val old = parse(raw,route)
            return Journal(route,emptyList(),old?.limits ?: Limits(),
                old?.entries.orEmpty().filter { it.status != "pending" })
        }
    }
}
