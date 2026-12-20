package `in`.ashinsabu.flick

import android.content.Context
import android.content.SharedPreferences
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

internal fun pendingDays(next: LocalDate, today: LocalDate, history: Long = 7): List<LocalDate> =
    (history downTo 1L).map { today.minusDays(it) }.filter { it >= next }

internal fun SharedPreferences.uploadDue(today: LocalDate): Boolean =
    getString("next", null)?.let { LocalDate.parse(it) < today } == true

internal fun FlickApp.queueMidnight(tag: String, account: String, next: LocalDate, reset: Boolean) {
    val now = ZonedDateTime.now()
    val due = next.plusDays(1).atStartOfDay(now.zone)
    val request = OneTimeWorkRequestBuilder<CircleWorker>()
        .setInitialDelay(Duration.between(now, due).toMillis().coerceAtLeast(0), TimeUnit.MILLISECONDS)
        .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
        .addTag(tag).setInputData(workDataOf("account" to account)).build()
    WorkManager.getInstance(this).enqueueUniqueWork("$tag-$next",
        if (reset) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP, request)
}

internal suspend fun FlickApp.uploadCompleted(prefs: android.content.SharedPreferences, today: LocalDate,
                                             history: Long = 7, submit: (LocalDate, Long) -> Unit) {
    replayCompleted(prefs, today, history, { day ->
        val total = withContext(Dispatchers.Main) { stats.completedTotal(day) }
        check(today == LocalDate.now())
        total
    }, submit)
}

// Advance only after server acknowledgement. A lost reply repeats the same
// date, which both backends treat as idempotent.
internal suspend fun replayCompleted(prefs: android.content.SharedPreferences, today: LocalDate,
                                     history: Long, read: suspend (LocalDate) -> Long,
                                     submit: (LocalDate, Long) -> Unit) {
    val next = LocalDate.parse(prefs.getString("next", null))
    for (day in pendingDays(next, today, history)) {
        submit(day, read(day))
        check(prefs.edit().putString("next", day.plusDays(1).toString()).commit())
    }
}

private const val ORIGINAL = "friend_circle_rest"
internal data class JoinedCircle(val key: String, val name: String, val code: String)

internal class FriendCircle(private val app: FlickApp) {
    private val index = app.getSharedPreferences("circle_index", Context.MODE_PRIVATE)
    private val circles = mutableMapOf<String, CircleAccount>()
    private val changes = Mutex()
    private val ids get() = index.getStringSet("ids", null)?.toList() ?: listOf(ORIGINAL)
    val configured get() = account(ORIGINAL).configured
    val joined = MutableStateFlow<List<JoinedCircle>>(emptyList())

    init { publish() }

    @Synchronized
    fun account(id: String): CircleAccount = circles.getOrPut(id) { CircleAccount(app, id) }

    @Synchronized
    fun publish() {
        joined.value = ids.mapNotNull { account(it).summary() }
    }

    fun schedule(reset: Boolean = false) = ids.forEach { account(it).schedule(reset) }

    suspend fun enroll(create: Boolean, username: String, input: String): String = withContext(Dispatchers.IO) {
        changes.withLock {
            if (!create && joined.value.any { it.code == input }) throw CircleError("duplicate")
            // Reuse a pending key on retry if the network dropped after the server inserted the row.
            val request = if (create) "create:$input" else "join:$input"
            val id = index.getString(request, null) ?: UUID.randomUUID().toString().also {
                check(index.edit().putString(request, it).commit())
            }
            val item = account(id)
            item.enroll(create, username, input)
            check(index.edit().putStringSet("ids", (ids + id).toSet()).remove(request).commit())
            publish()
            item.schedule()
            item.checkWinner()
            id
        }
    }

    // Include incomplete joins: the server may have committed before a lost response.
    suspend fun deleteMemberships() = withContext(Dispatchers.IO) {
        changes.withLock {
            val pending = index.all.filterKeys { it.startsWith("join:") || it.startsWith("create:") }
                .values.filterIsInstance<String>()
            for (id in (ids + pending).distinct()) {
                val member = account(id)
                if (member.active || id in pending) member.leave()
            }
            check(index.edit().clear().commit())
            publish()
        }
    }

    suspend fun leave(id: String) = withContext(Dispatchers.IO) {
        changes.withLock {
            account(id).leave()
            check(index.edit().putStringSet("ids", (ids - id).toSet()).commit())
            publish()
        }
    }
}

internal class CircleAccount(private val app: FlickApp, private val id: String) {
    val synced = MutableStateFlow<LocalDate?>(null)
    private val prefs = app.getSharedPreferences(id, Context.MODE_PRIVATE)
    private val lock = Mutex()
    private val endpoint = BuildConfig.SUPABASE_URL.trimEnd('/')
    private val key = BuildConfig.SUPABASE_PUBLISHABLE_KEY
    val configured = endpoint.startsWith("https://") && key.startsWith("sb_publishable_")
    val active get() = prefs.contains("next")
    fun pending(today: LocalDate) = configured && prefs.uploadDue(today)
    private fun api(today: LocalDate = LocalDate.now()): CircleRest {
        check(configured)
        val device = MembershipKey.read(prefs, id, create = !active)
        return CircleRest(endpoint, key, device, today)
    }

    private val tag = if (id == ORIGINAL) "circle-midnight" else "midnight-$id"
    private val resultTag = if (id == ORIGINAL) "circle-result" else "result-$id"

    fun summary(): JoinedCircle? {
        if (!active) return null
        return JoinedCircle(id, prefs.getString("title", null) ?: "Friend Circle", prefs.getString("code", null).orEmpty())
    }

    // Only schedule after opting in. WorkManager persists the request across reboots.
    fun schedule(reset: Boolean = false) {
        if (!configured) return
        val next = prefs.getString("next", null) ?: return
        app.queueMidnight(tag, id, LocalDate.parse(next), reset)
    }

    private fun remember(me: Member) {
        val edit = prefs.edit().putString("code", me.code).putString("title", me.title)
        if (!active) edit.putString("next", me.joined.toString())
        check(edit.commit())
    }

    suspend fun enroll(create: Boolean, username: String, input: String) = lock.withLock {
        val (me, _) = api().membership(if (create) "create" else "join", username, input, input)
        remember(me)
    }

    suspend fun report(name: String?, reason: String) = withContext(Dispatchers.IO) {
        lock.withLock {
            check(active)
            api().report(if (name == null) "circle" else "member", name.orEmpty(), reason)
        }
    }

    suspend fun board(): Board = withContext(Dispatchers.IO) {
        lock.withLock {
            if (!active) throw CircleError("missing")
            val rest = api()
            try {
                val (me, members) = rest.membership("view", "", "")
                remember(me)
                app.circle.publish()
                checkWinner()
                rest.board(me, members)
            } catch (e: CircleError) {
                if (e.reason == "missing") clear()
                throw e
            }
        }
    }

    suspend fun leave() = lock.withLock {
        api().leave()
        clear()
    }

    private fun clear() {
        check(prefs.edit().clear().commit())
        WorkManager.getInstance(app).cancelAllWorkByTag(tag)
        app.circle.publish()
    }

    fun checkWinner() {
        val week = LocalDate.now().weekStart().toString()
        if (!active || prefs.getString("announced", null) == week) return
        val work = OneTimeWorkRequestBuilder<WinnerWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 5, TimeUnit.MINUTES)
            .addTag(tag).setInputData(workDataOf("account" to id)).build()
        WorkManager.getInstance(app).enqueueUniqueWork("$resultTag-$week", ExistingWorkPolicy.KEEP, work)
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
                val winner = result.getString("winner")
                if ("title:$id" in app.blocked.value || "$id:$winner" in app.blocked.value) {
                    prefs.edit().putString("announced", week).apply()
                    return@withLock true
                }
                val channel = "circle_results"
                manager.createNotificationChannel(NotificationChannel(channel, "Weekly winners",
                    NotificationManager.IMPORTANCE_DEFAULT))
                val message = if (result.isNull("total")) "Former member" else {
                    "$winner won with ${formatDistance(result.getLong("total"))}!"
                }
                val notification = Notification.Builder(app, channel)
                    .setSmallIcon(R.drawable.ic_limit_notification)
                    .setContentTitle("${summary()?.name} · Weekly winner")
                    .setContentText(message)
                    .setAutoCancel(true)
                    .build()
                manager.notify("$resultTag-$week", 1, notification)
            }
            prefs.edit().putString("announced", week).commit()
        }
    }

    suspend fun sync() = withContext(Dispatchers.IO) {
        lock.withLock {
            if (!configured || !active) return@withLock
            val today = LocalDate.now()
            if (!pending(today)) {
                schedule(reset = true)
                return@withLock
            }
            app.uploadCompleted(prefs, today, submit = api(today)::submit)
            schedule()
            synced.value = today
            checkWinner()
        }
    }
}

open class CircleWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        val app = applicationContext as FlickApp
        val account = inputData.getString("account") ?: ORIGINAL
        when {
            account != GLOBAL -> app.circle.account(account).sync()
            inputData.getBoolean("profile", false) -> app.global.syncProfile()
            else -> app.global.sync()
        }
        Result.success()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        Result.retry()
    }
}

open class WinnerWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        val app = applicationContext as FlickApp
        val account = inputData.getString("account") ?: ORIGINAL
        val done = if (account == GLOBAL) app.global.announce(inputData.getString("week")!!)
            else app.circle.account(account).announce()
        if (done) Result.success() else Result.retry()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        Result.retry()
    }
}
