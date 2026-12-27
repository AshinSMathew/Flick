package `in`.ashinsabu.flick.journey

import kotlin.math.*

internal val City.category get() = when {
    kind == "N" -> "Neighbourhood"
    kind == "L" || population == 0 && !capital -> "Locality"
    capital -> "Capital"
    population >= 100000 -> "City"
    kind == "A" -> "Municipality"
    population >= 5000 -> "Town"
    else -> "Village"
}

// Proximity hints only. GeoNames supplies points, not municipal polygons.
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
    return Discovery(city, offset + a.distance(nearest), gap > 0L)
}

internal fun Route.discoverLeg(i: Int, index: PlaceIndex): List<Discovery> {
    val a = stops[i].at
    val b = stops[i+1].at
    val length = offsets[i+1]-offsets[i]
    val pieces = ceil(length/(60.0*KM)).toInt().coerceAtLeast(1)
    val candidates = mutableMapOf<String,Discovery>()
    for (j in 0 until pieces) {
        val midpoint = a.toward(b,(j+.5)/pieces)
        for (city in index.nearby(midpoint,length/(2.0*KM*pieces)+3.1)) {
            if (city.at == a || city.at == b || city.id in candidates) continue
            val event = approach(a,b,city,offsets[i]) ?: continue
            candidates[city.id] = event
        }
    }
    return candidates.values.sortedBy { it.distance }
}

internal data class Limits(val day: String = "", val count: Int = 0, val last: Long = 0) {
    fun today(date: String) = if (date == day) count else 0
    fun allows(date: String, now: Long, maximum: Int) =
        today(date) < maximum && (last == 0L || now-last >= 4*60*60*1000L)
}

internal data class Journal(val route: Route, val entries: List<Discovery>, val limits: Limits = Limits()) {
    val due = entries.firstOrNull { it.status == "pending" }?.distance ?: Long.MAX_VALUE
    fun encode() = route.encode() + "\n#log ${limits.day}|${limits.count}|${limits.last}\n" +
        entries.joinToString("\n") { it.encode() }

    // Only inspect new geometry at leg boundaries. Future proximity events are
    // indexed by cumulative distance. No spatial query is needed on a scroll.
    fun advance(total: Long, index: PlaceIndex, migration: Boolean): Journal {
        val path = route.extend(total,index)
        if (path === route && !migration) return this
        val records = entries.toMutableList()
        val known = records.mapTo(hashSetOf()) { it.city.id }
        val stops = path.stops.mapTo(hashSetOf()) { it.id }
        val first = if (migration) 0 else route.stops.lastIndex
        for (i in first until path.stops.lastIndex) {
            val end = path.offsets[i+1]
            if (!migration || end > total) {
                val nearby = path.discoverLeg(i,index)
                var prior = Long.MIN_VALUE/2
                for (event in nearby) {
                    if (event.city.id in stops || event.distance-prior < KM/2 ||
                        (migration && event.distance <= total) || !known.add(event.city.id)) continue
                    records.add(event)
                    prior = event.distance
                }
            }
            val place = path.stops[i+1]
            if (place.at != path.origin.at && known.add(place.id)) {
                records.add(Discovery(place,end,false,status=if (migration && end<=total) "historical" else "pending"))
            }
        }
        return Journal(path,records.sortedBy { it.distance },limits)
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
        return Journal(route,updated,cap) to if (notify) arrived else emptyList()
    }

    companion object {
        fun parse(raw: String, route: Route): Journal? = runCatching {
            val rows = raw.substringAfter("\n#log ","").lineSequence()
            val f = rows.first().split('|')
            val limits = Limits(f[0],f[1].toInt(),f[2].toLong())
            Journal(route,rows.drop(1).filter { it.isNotBlank() }.map(Discovery::parse).toList(),limits)
        }.getOrNull()
    }
}
