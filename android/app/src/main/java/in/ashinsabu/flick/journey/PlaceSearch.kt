package `in`.ashinsabu.flick.journey

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.os.CancellationSignal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.zip.GZIPInputStream
import kotlin.math.abs

// One read-only handle per app. Stream the versioned asset to private cache once;
// only the country aliases and a bounded result set are materialised in Kotlin.
internal class PlaceIndex(private val context: Context) : AutoCloseable {
    private val handle = lazy {
        val target = File(context.cacheDir, "journey-places-v4.db")
        if (!target.exists()) {
            val temp = File.createTempFile("places-", ".tmp", context.cacheDir)
            try {
                GZIPInputStream(context.assets.open("journey/places.pack")).use { source ->
                    temp.outputStream().use { source.copyTo(it, 65536) }
                }
                if (!temp.renameTo(target) && !target.exists()) throw IOException("Place index unavailable")
                File(context.cacheDir, "journey-places-v3.db").delete()
            } finally { temp.delete() }
        }
        SQLiteDatabase.openDatabase(target.path, null, SQLiteDatabase.OPEN_READONLY or
            SQLiteDatabase.NO_LOCALIZED_COLLATORS)
    }
    private val db by handle
    override fun close() { if (handle.isInitialized()) db.close() }

    private val countries by lazy {
        buildMap<String,String> {
            db.rawQuery("SELECT code,aliases FROM country",null).use { rows ->
                while (rows.moveToNext()) rows.getString(1).split('|').forEach { put(it,rows.getString(0)) }
            }
        }
    }

    private fun places(source: String, args: List<String>, signal: CancellationSignal?): List<City> {
        val sql = """SELECT p.name,c.name,r.name,p.lat,p.lon,p.pop,c.continent,p.id,p.kind
            FROM place p JOIN region r ON p.area=r.id JOIN country c ON c.code=r.code $source"""
        return db.rawQuery(sql,args.toTypedArray(),signal).use { rows ->
            buildList {
                while (rows.moveToNext()) add(City(rows.getString(0),rows.getString(1),rows.getString(2),rows.getString(6),
                    Point(rows.getInt(3)/1e5,rows.getInt(4)/1e5),rows.getInt(5), rows.getInt(7)<=241,rows.getString(8).orEmpty()))
            }
        }
    }

    // Latitude range uses the packaged B-tree. Split longitude at the date line.
    fun nearby(at: Point, km: Double): List<City> {
        val dy = km / 110.0
        val dx = if (abs(at.lat)+dy >= 90) 180.0 else
            (dy / kotlin.math.cos(Math.toRadians(abs(at.lat)+dy))).coerceAtMost(180.0)
        fun units(n: Double) = (n * 1e5).toInt().toString()
        val west = at.lon - dx
        val east = at.lon + dx
        val wrap = west < -180 || east > 180
        val bounds = if (wrap) "(p.lon>=? OR p.lon<=?)" else "p.lon BETWEEN ? AND ?"
        return places("WHERE p.lat BETWEEN ? AND ? AND $bounds ORDER BY p.id LIMIT 384",
            listOf(units(at.lat-dy), units(at.lat+dy), units(if (west < -180) west+360 else west),
                units(if (east > 180) east-360 else east)), null)
    }

    fun restore(city: City) = if (city.continent.isNotEmpty()) city else
        nearby(city.at, 1.0).firstOrNull { it.at == city.at && it.country == city.country } ?: city

    val hubs by lazy { places("WHERE p.id<=640 ORDER BY p.id", emptyList(), null) }

    suspend fun search(query: String): List<City> {
        val term = query.searchKey()
        if (term.length < 2) return emptyList()
        return withContext(Dispatchers.IO) {
            suspendCancellableCoroutine { continuation ->
                val signal = CancellationSignal()
                continuation.invokeOnCancellation { signal.cancel() }
                continuation.resumeWith(runCatching { lookup(term, query, signal) })
            }
        }
    }

    private fun lookup(term: String, raw: String, signal: CancellationSignal): List<City> {
        val suffix = countries.keys.filter { term.endsWith(" " + it) }.maxByOrNull { it.length }
        val country = suffix?.let { countries[it] }
        val area = if (country == null && ',' in raw) raw.substringAfter(',').searchKey() else ""
        val name = when {
            suffix != null -> term.removeSuffix(" " + suffix)
            area.isNotEmpty() -> raw.substringBefore(',').searchKey()
            else -> term
        }
        if (name.isEmpty()) return emptyList()
        val candidates = linkedSetOf<City>()
        fun add(rows: List<City>) {
            for (row in rows) {
                if (area.isNotEmpty() && !row.region.searchKey().contains(area)) continue
                if (candidates.none { it.label == row.label }) candidates.add(row)
                if (candidates.size == 7) break
            }
        }
        fun featured(code: String) = places(
            "JOIN featured f ON f.pid=p.id WHERE f.code=? ORDER BY p.id LIMIT 7",listOf(code),signal)
        val exactCountry = countries[term]
        if (exactCountry != null) return featured(exactCountry)

        // The lookup table's primary key is (normalised term, place id).
        // Lower place IDs are capitals first, then larger populations.
        val filter = if (country == null) "" else " AND r.code=?"
        val parameters = listOfNotNull(country)
        fun names(prefix: String, limit: Int) = places(
            """JOIN lookup k ON k.pid=p.id WHERE k.term>=? AND k.term<? $filter
                GROUP BY p.id ORDER BY MAX(k.term=?) DESC,p.id LIMIT $limit""",
            listOf(prefix,prefix+"\uFFFF")+parameters+name,signal)
        val direct = names(name,48)
        val sorted = direct.sortedWith(compareBy<City> { city ->
            val key = city.name.searchKey()
            when {
                key == name -> 0
                key.startsWith(name) -> 1
                else -> 2
            }
        }.thenByDescending { it.population })
        val match = if (country == null && area.isEmpty() && term.length >= 3)
            countries.entries.filter { it.key.startsWith(term) && it.key.length > 3 }
                .minByOrNull { it.key.length } else null
        if (match != null) {
            add(sorted.take(3))
            add(featured(match.value).take(2))
        }
        add(sorted)
        if (candidates.size < 7 && name.length >= 3) {
            // Bounded fallback for fragments and one edit, including adjacent transpositions.
            val near = if (name.length >= 4) names(name.take(2),160) else emptyList()
            val popular = places("WHERE p.id<=2500 $filter ORDER BY p.id",parameters,signal)
            val partial = mutableListOf<City>()
            val fuzzy = mutableListOf<City>()
            for (city in near + popular) {
                signal.throwIfCanceled()
                val key = city.name.searchKey()
                if (name in key) partial.add(city)
                else if (name.length >= 4 && oneEdit(name,key)) fuzzy.add(city)
            }
            add(partial)
            if (candidates.size < 7) add(fuzzy)
        }
        return candidates.toList()
    }
}

private fun oneEdit(a: String, b: String): Boolean {
    if (abs(a.length-b.length)>1) return false
    val i = a.commonPrefixWith(b).length
    return when {
        a.length > b.length -> a.drop(i+1) == b.drop(i)
        b.length > a.length -> b.drop(i+1) == a.drop(i)
        i == a.length -> true
        else -> a.drop(i+1) == b.drop(i+1) || (i+1<a.length &&
            a[i]==b[i+1] && b[i]==a[i+1] && a.drop(i+2)==b.drop(i+2))
    }
}
