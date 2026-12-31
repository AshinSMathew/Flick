package `in`.ashinsabu.flick.journey

import `in`.ashinsabu.flick.BuildConfig
import `in`.ashinsabu.flick.country
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.round

private fun requestPlaces(path: String): String {
    val http = URL(BuildConfig.FLICK_PHOTON_URL + path).openConnection() as HttpURLConnection
    try {
        http.connectTimeout = 6000
        http.readTimeout = 9000
        http.useCaches = false
        http.instanceFollowRedirects = false
        http.setRequestProperty("User-Agent", "FlickAndroid/ScrollJourney")
        http.setRequestProperty("Accept", "application/json")
        if (http.responseCode != 200) throw IOException("Place service HTTP " + http.responseCode)
        return http.inputStream.bufferedReader().use { input ->
            val buffer = CharArray(8192)
            buildString {
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    if (length + n > 512_000) throw IOException("Place response too large")
                    append(buffer, 0, n)
                }
            }
        }
    } finally { http.disconnect() }
}

private fun JSONObject.field(key: String) =
    if (isNull(key)) "" else optString(key).replace(Regex("[\\p{Cntrl}]"), " ").trim().take(160)

internal fun photonPlaces(body: String): List<City> {
    val features = try { JSONObject(body).getJSONArray("features") }
        catch (e: org.json.JSONException) { throw IOException("Invalid place response", e) }
    return buildList {
        for (i in 0 until features.length()) {
            val feature = features.optJSONObject(i) ?: continue
            val props = feature.optJSONObject("properties") ?: continue
            val geometry = feature.optJSONObject("geometry") ?: continue
            if (geometry.field("type") != "Point") continue
            val coords = geometry.optJSONArray("coordinates") ?: continue
            val lon = coords.optDouble(0)
            val lat = coords.optDouble(1)
            if (lat !in -85.051128..85.051128 || lon !in -180.0..180.0) continue
            val code = props.field("countrycode").uppercase()
            val nation = country(code) ?: continue
            val name = props.field("name")
            val kind = props.field("osm_value")
            if (name.isBlank() || props.field("housenumber").isNotEmpty()) continue
            if (props.field("type") !in setOf("city","locality","district") &&
                !(props.field("osm_key") == "place" && kind in settlements)) continue
            val region = listOf("state","county","city").map { props.field(it) }
                .firstOrNull { it.isNotBlank() && it != name }.orEmpty()
            add(City(name, props.field("country").ifBlank { nation.name }, region, "",
                Point(lat,lon), 0, kind = kind, countryCode = code))
        }
    }.distinctBy { it.id }
}

private val settlements = listOf("city","town","village","hamlet","suburb","neighbourhood")

// Search results are never written to disk. Only the chosen origin and route journal persist.
internal class PlaceIndex(private val read: (String) -> String = ::requestPlaces) {
    @OptIn(ExperimentalCoroutinesApi::class)
    private val searchIO = Dispatchers.IO.limitedParallelism(2)
    suspend fun search(query: String): List<City> {
        val term = query.trim()
        if (term.searchKey().length < 2) return emptyList()
        return withContext(searchIO) {
            val q = URLEncoder.encode(term, "UTF-8")
            photonPlaces(read("/api/?q=$q&lang=en&layer=city&layer=locality&layer=district&limit=16"))
                .sortedByDescending { it.name.searchKey() == term.searchKey() }.take(7)
        }
    }

    // Called by the serial journey worker on Dispatchers.IO. Reuse nearby results
    // across short road segments without keeping a local gazetteer.
    private data class Area(val center: Point, val radius: Double, val cities: List<City>)
    private val areas = mutableMapOf<Boolean, Area>()

    fun nearby(at: Point, km: Double, destinations: Boolean = false): List<City> {
        val radius = if (destinations) maxOf(60.0, km + 10) else maxOf(12.0, km + 3)
        val area = areas[destinations]?.takeIf {
            it.center.distance(at) / KM.toDouble() + km <= it.radius
        } ?: run {
            fun rounded(n: Double) = round(n * 100) / 100
            val center = Point(rounded(at.lat), rounded(at.lon))
            val tags = (if (destinations) settlements.take(2) else settlements)
                .joinToString("") { "&osm_tag=place:$it" }
            val path = "/reverse/?lat=" + center.lat + "&lon=" + center.lon +
                "&lang=en&radius=$radius&limit=50$tags"
            Area(center, radius, photonPlaces(read(path))).also { areas[destinations] = it }
        }
        return area.cities.filter { at.distance(it.at) <= km * KM }
    }
}
