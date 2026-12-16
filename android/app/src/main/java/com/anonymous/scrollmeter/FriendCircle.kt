package com.anonymous.scrollmeter

import android.content.Context
import androidx.work.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URL
import java.time.Duration
import java.time.LocalDate
import java.time.ZonedDateTime
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.net.ssl.HttpsURLConnection

internal data class Friend(val name: String, val self: Boolean, val total: Long?)
internal data class Board(val code: String, val id: String, val members: List<Friend>)
internal class CircleError(val reason: String) : Exception(reason)

internal fun pendingDays(next: LocalDate, today: LocalDate): List<LocalDate> =
    (7L downTo 1L).map { today.minusDays(it) }.filter { it >= next }

internal class FriendCircle(private val app: ScrollMeterApp) {
    private val prefs = app.getSharedPreferences("friend_circle", Context.MODE_PRIVATE)
    private val lock = Mutex()
    private val endpoint = BuildConfig.SUPABASE_URL.trimEnd('/')
    private val key = BuildConfig.SUPABASE_PUBLISHABLE_KEY
    val configured = endpoint.startsWith("https://") && key.startsWith("sb_publishable_")
    val active get() = prefs.contains("next")
    private val device by lazy {
        prefs.getString("device", null) ?: UUID.randomUUID().toString().also {
            check(prefs.edit().putString("device", it).commit())
        }
    }

    // Only schedule after opting in. WorkManager persists the request across reboots.
    fun schedule(reset: Boolean = false) {
        if (!configured || !active) return
        val now = ZonedDateTime.now()
        val next = LocalDate.parse(prefs.getString("next", null))
        val due = next.plusDays(1).atStartOfDay(now.zone)
        val request = OneTimeWorkRequestBuilder<CircleWorker>()
            .setInitialDelay(Duration.between(now, due).toMillis().coerceAtLeast(0), TimeUnit.MILLISECONDS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .addTag("circle-midnight")
            .build()
        WorkManager.getInstance(app).enqueueUniqueWork("circle-midnight-$next",
            if (reset) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP, request)
    }

    private fun rpc(action: String, today: LocalDate, fields: JSONObject = JSONObject()): JSONObject {
        check(configured)
        fields.put("device", device).put("action", action).put("local_day", today.toString())
        val http = URL("$endpoint/rest/v1/rpc/friend_circle").openConnection() as HttpsURLConnection
        try {
            http.connectTimeout = 10000
            http.readTimeout = 15000
            http.instanceFollowRedirects = false
            http.requestMethod = "POST"
            http.setRequestProperty("apikey", key)
            http.setRequestProperty("Content-Type", "application/json")
            http.doOutput = true
            http.outputStream.use { it.write(fields.toString().toByteArray()) }
            if (http.responseCode !in 200..299) throw CircleError("server")
            val result = JSONObject(http.inputStream.bufferedReader().use { it.readText() })
            if (result.has("error")) throw CircleError(result.getString("error"))
            return result
        } finally {
            http.disconnect()
        }
    }

    suspend fun board(action: String, name: String, invite: String, day: LocalDate): Board? = withContext(Dispatchers.IO) {
        lock.withLock {
            if (action == "leave") {
                rpc(action, LocalDate.now())
                clear()
                return@withLock null
            }
            val fields = JSONObject()
            if (action != "view") fields.put("username_input", name.trim())
            if (action == "join") fields.put("invite", invite.toInt())
            if (action == "view") fields.put("score_day", day.toString())
            val result = try {
                rpc(action, LocalDate.now(), fields)
            } catch (e: CircleError) {
                if (e.reason == "missing") clear()
                throw e
            }
            val members = result.getJSONArray("members")
            val board = Board(result.getString("code"), result.getString("id"),
                List(members.length()) { i ->
                    val row = members.getJSONObject(i)
                    Friend(row.getString("name"), row.getBoolean("self"),
                        if (row.isNull("total")) null else row.getLong("total"))
                })
            if (!active) {
                check(prefs.edit().putString("next", result.getString("joined")).commit())
                schedule()
            }
            board
        }
    }

    private fun clear() {
        prefs.edit().remove("next").apply()
        WorkManager.getInstance(app).cancelAllWorkByTag("circle-midnight")
    }

    suspend fun sync() = withContext(Dispatchers.IO) {
        lock.withLock {
            if (!configured || !active) return@withLock
            val today = LocalDate.now()
            val next = LocalDate.parse(prefs.getString("next", null))
            for (day in pendingDays(next, today)) {
                val total = withContext(Dispatchers.Main) { app.stats.completedTotal(day) }
                check(today == LocalDate.now())
                rpc("submit", today, JSONObject().put("score_day", day.toString()).put("distance_um", total))
                check(prefs.edit().putString("next", day.plusDays(1).toString()).commit())
            }
            schedule(reset = true)
        }
    }
}

class CircleWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        (applicationContext as ScrollMeterApp).circle.sync()
        Result.success()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        Result.retry()
    }
}
