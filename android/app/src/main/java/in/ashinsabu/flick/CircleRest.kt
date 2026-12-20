package `in`.ashinsabu.flick

import org.json.JSONArray
import org.json.JSONObject
import java.net.URL
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.LocalDate
import java.util.Locale
import javax.net.ssl.HttpsURLConnection

internal data class Member(val id: String, val name: String, val code: String, val joined: LocalDate, val title: String = "Circle $code")
internal data class Score(val member: String, val day: LocalDate, val distance: Long)

internal fun weeklyBoard(me: Member, members: List<Member>, scores: List<Score>, today: LocalDate): Board {
    val start = today.weekStart()
    val totals = scores.filter { it.day >= start && it.day < today }
        .groupBy { it.member }.mapValues { (_, days) -> days.sumOf { it.distance } }
    return Board(me.code, members.filter { it.code == me.code }.map {
        Friend(it.name, it.id == me.id, totals[it.id])
    }.sortedWith(compareByDescending<Friend> { it.total }.thenBy { it.name.lowercase(Locale.ROOT) }))
}

internal class CircleRest(private val endpoint: String, private val key: String,
                          private val device: String, private val today: LocalDate) {
    private val id = MessageDigest.getInstance("SHA-256").digest(device.toByteArray())
        .joinToString("") { "%02x".format(it) }

    private fun request(path: String, body: JSONObject? = null, method: String = if (body == null) "GET" else "POST",
                        ignoreDuplicates: Boolean = false, rpc: Boolean = false): List<JSONObject> {
        val http = URL("$endpoint/rest/v1/$path").openConnection() as HttpsURLConnection
        try {
            http.connectTimeout = 10000
            http.readTimeout = 15000
            http.instanceFollowRedirects = false
            http.useCaches = false
            http.requestMethod = method
            http.setRequestProperty("apikey", key)
            http.setRequestProperty("x-circle-device", device)
            http.setRequestProperty("x-circle-day", today.toString())
            if (body != null) {
                http.setRequestProperty("Content-Type", "application/json")
                if (!rpc) http.setRequestProperty("Prefer", if (ignoreDuplicates)
                    "resolution=ignore-duplicates,return=minimal" else "return=minimal")
                http.doOutput = true
                http.outputStream.use { it.write(body.toString().toByteArray()) }
            }
            if (http.responseCode !in 200..299) {
                val error = http.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                val reason = listOf("taken", "pending", "clock", "limit", "missing", "profile")
                    .firstOrNull { error.contains("circle_$it") }
                throw CircleError(reason ?: if (http.responseCode == 409) "conflict" else "server")
            }
            if (rpc) {
                val value = JSONObject(http.inputStream.bufferedReader().use { it.readText() })
                if (value.has("error")) throw CircleError(value.getString("error"))
                return listOf(value)
            }
            if (method != "GET") return emptyList()
            val rows = JSONArray(http.inputStream.bufferedReader().use { it.readText() })
            return List(rows.length()) { rows.getJSONObject(it) }
        } finally {
            http.disconnect()
        }
    }

    fun report(kind: String, reference: String, reason: String, week: LocalDate? = null) {
        request("rpc/flick_report", JSONObject().put("kind", kind).put("reference", reference)
            .put("reason_code", reason).put("winning_week", week?.toString()), rpc = true)
    }

    fun global(operation: String, args: JSONObject = JSONObject()): JSONObject =
        request("rpc/global_leaderboard", args.put("operation", operation), rpc = true).single()

    private fun members() = request("circle_members?select=id,username,code,joined,circle_name&order=id").map {
        Member(it.getString("id"), it.getString("username"), it.getString("code"),
            LocalDate.parse(it.getString("joined")), it.getString("circle_name"))
    }

    fun membership(action: String, username: String, invite: String, title: String = ""): Pair<Member, List<Member>> {
        var people = members()
        if (people.isEmpty() && action in listOf("create", "join")) {
            val create = action == "create"
            val random = SecureRandom()
            for (attempt in 1..10) {
                val code = if (create) (100000 + random.nextInt(900000)).toString() else invite
                try {
                    request("circle_members", JSONObject().put("username", username.trim())
                        .put("code", code.toInt()).put("creating", create)
                        .apply { if (create) put("circle_name", title.trim()) })
                } catch (e: CircleError) {
                    if (e.reason != "conflict") throw e
                }
                people = members()
                if (create && people.isEmpty()) continue
                if (people.isEmpty()) throw CircleError("invite")
                break
            }
            if (people.isEmpty()) throw CircleError("limit")
        }
        val me = people.firstOrNull { it.id == id } ?: throw CircleError("missing")
        return me to people
    }

    fun board(me: Member, people: List<Member>): Board {
        val scores = if (today == today.weekStart()) emptyList() else
            request("circle_distances?select=member,day,distance&day=gte.${today.weekStart()}&day=lt.$today").map {
                Score(it.getString("member"), LocalDate.parse(it.getString("day")), it.getLong("distance"))
            }
        return weeklyBoard(me, people, scores, today)
    }

    fun leave() {
        request("circle_members?id=eq.$id", method = "DELETE")
    }

    fun submit(day: LocalDate, distance: Long) {
        require(day < today && distance >= 0)
        request("circle_distances", JSONObject().put("day", day.toString()).put("distance", distance),
            ignoreDuplicates = true)
    }

    fun winner(): JSONObject {
        val start = today.weekStart()
        val me = membership("view", "", "").first
        if (me.joined >= start) return JSONObject()
        val path = "circle_results?select=winner,total&week_start=eq.${start.minusWeeks(1)}"
        request(path).firstOrNull()?.let { return it }
        try {
            request("circle_results", JSONObject().put("week_start", start.minusWeeks(1).toString()))
        } catch (e: CircleError) {
            if (e.reason == "pending") return JSONObject().put("pending", true)
            if (e.reason != "conflict") throw e
        }
        return request(path).firstOrNull() ?: throw CircleError("server")
    }
}
