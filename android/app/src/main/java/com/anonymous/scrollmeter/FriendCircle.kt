package com.anonymous.scrollmeter

import android.content.Context
import android.app.Notification
import android.app.NotificationManager
import android.app.NotificationChannel
import kotlinx.coroutines.flow.MutableStateFlow
import androidx.work.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.LocalDate
import java.time.ZonedDateTime
import java.util.UUID
import java.util.concurrent.TimeUnit

internal data class Friend(val name: String, val self: Boolean, val total: Long?)
internal data class Board(val code: String, val members: List<Friend>)
internal class CircleError(val reason: String) : Exception(reason)

internal fun pendingDays(next: LocalDate, today: LocalDate): List<LocalDate> =
    (7L downTo 1L).map { today.minusDays(it) }.filter { it >= next }

internal class FriendCircle(private val app: ScrollMeterApp) {
    val synced = MutableStateFlow<LocalDate?>(null)
    private val prefs = app.getSharedPreferences("friend_circle_rest", Context.MODE_PRIVATE)
    private val lock = Mutex()
    private val endpoint = BuildConfig.SUPABASE_URL.trimEnd('/')
    private val key = BuildConfig.SUPABASE_PUBLISHABLE_KEY
    val configured = endpoint.startsWith("https://") && key.startsWith("sb_publishable_")
    val active get() = prefs.contains("next")
    private fun api(today: LocalDate = LocalDate.now()): CircleRest {
        check(configured)
        val device = prefs.getString("device", null) ?: UUID.randomUUID().toString().also {
            check(prefs.edit().putString("device", it).commit())
        }
        return CircleRest(endpoint, key, device, today)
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

    suspend fun board(action: String, name: String, invite: String): Board? = withContext(Dispatchers.IO) {
        lock.withLock {
            val rest = api()
            if (action == "leave") {
                rest.leave()
                clear()
                return@withLock null
            }
            val (me, members) = try {
                rest.membership(action, name, invite)
            } catch (e: CircleError) {
                if (e.reason == "missing") clear()
                throw e
            }
            if (!active) {
                check(prefs.edit().putString("next", me.joined.toString()).commit())
                schedule()
            }
            checkWinner()
            rest.board(me, members)
        }
    }

    private fun clear() {
        prefs.edit().remove("device").remove("next").remove("announced").apply()
        WorkManager.getInstance(app).cancelAllWorkByTag("circle-midnight")
    }

    fun askForAlerts(): Boolean {
        if (prefs.getBoolean("asked", false)) return false
        prefs.edit().putBoolean("asked", true).apply()
        return true
    }

    fun checkWinner() {
        val week = LocalDate.now().weekStart().toString()
        if (!active || prefs.getString("announced", null) == week) return
        val work = OneTimeWorkRequestBuilder<WinnerWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 5, TimeUnit.MINUTES)
            .addTag("circle-midnight").build()
        WorkManager.getInstance(app).enqueueUniqueWork("circle-result-$week", ExistingWorkPolicy.KEEP, work)
    }

    suspend fun announce(): Boolean = withContext(Dispatchers.IO) {
        lock.withLock {
            val today = LocalDate.now()
            val week = today.weekStart().toString()
            if (!active || !configured || prefs.getString("announced", null) == week) return@withLock true
            val result = try {
                api(today).winner()
            } catch (e: CircleError) {
                if (e.reason != "missing") throw e
                clear()
                return@withLock true
            }
            if (result.optBoolean("pending")) return@withLock false
            val manager = app.getSystemService(NotificationManager::class.java)
            if (!result.isNull("winner")) {
                if (!manager.areNotificationsEnabled()) return@withLock true
                val channel = "circle_results"
                manager.createNotificationChannel(NotificationChannel(channel, "Weekly winners",
                    NotificationManager.IMPORTANCE_DEFAULT))
                val name = result.getString("winner")
                val distance = formatDistance(result.getLong("total"))
                val notification = Notification.Builder(app, channel)
                    .setSmallIcon(R.drawable.ic_limit_notification)
                    .setContentTitle("Friend Circle · Weekly winner")
                    .setContentText("$name won with $distance!")
                    .setAutoCancel(true)
                    .build()
                manager.notify("circle-$week", 1, notification)
            }
            prefs.edit().putString("announced", week).commit()
        }
    }

    suspend fun sync() = withContext(Dispatchers.IO) {
        lock.withLock {
            if (!configured || !active) return@withLock
            val today = LocalDate.now()
            val next = LocalDate.parse(prefs.getString("next", null))
            val rest = api(today)
            for (day in pendingDays(next, today)) {
                val total = withContext(Dispatchers.Main) { app.stats.completedTotal(day) }
                check(today == LocalDate.now())
                rest.submit(day, total)
                check(prefs.edit().putString("next", day.plusDays(1).toString()).commit())
            }
            schedule(reset = true)
            synced.value = today
            checkWinner()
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

class WinnerWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        if ((applicationContext as ScrollMeterApp).circle.announce()) Result.success() else Result.retry()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        Result.retry()
    }
}
