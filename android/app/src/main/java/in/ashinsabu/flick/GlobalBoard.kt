package `in`.ashinsabu.flick

import android.app.NotificationManager
import android.content.Context
import androidx.work.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.*
import java.util.UUID
import java.util.concurrent.TimeUnit

internal const val GLOBAL = "global-board"
internal const val RESULT_WEEK = "flick.global.week"
private const val ALERT = "global-result"
private const val REMOVE = "global-remove"
internal const val PAGE_SIZE = 25

// Sunday of the Global Leaderboard launch (v1.3.0). Never reset at New Year.
private val launchWeek = LocalDate.of(2026, 12, 13)
internal fun weekNumber(week: LocalDate) =
    java.time.temporal.ChronoUnit.WEEKS.between(launchWeek, week.weekStart()) + 1
internal data class WeeklyWinner(val week: LocalDate, val name: String?, val country: String?, val reference: String = "")

internal data class PublicRank(val rank: Long, val name: String, val country: String, val distance: Long, val reference: String = "")
internal data class GlobalPage(
    val week: LocalDate, val offset: Int, val checked: Long, val final: Boolean, val pending: Boolean,
    val count: Long, val top: List<PublicRank>, val rows: List<PublicRank>, val mine: PublicRank?
)
internal data class GlobalProfile(val name: String, val country: String)
internal fun utcWeek() = LocalDate.now(ZoneOffset.UTC).weekStart()
internal fun LocalDate.cutoff(): Instant = plusDays(9).atStartOfDay(ZoneOffset.UTC).toInstant()
internal fun resultWeek(value: String?): LocalDate? = runCatching { LocalDate.parse(value) }.getOrNull()
    ?.takeIf { it == it.weekStart() && it < utcWeek() && it.year in 1..9999 }

internal fun globalPage(json: JSONObject, offset: Int): GlobalPage {
    fun rank(row: JSONObject) = PublicRank(row.getLong("rank"), row.getString("name"),
        row.getString("country"), row.getLong("distance"), row.optString("ref", ""))
    fun ranks(key: String) = json.optJSONArray(key)?.let { array ->
        List(array.length()) { rank(array.getJSONObject(it)) }
    }.orEmpty()
    return GlobalPage(LocalDate.parse(json.getString("week")), offset, json.optLong("checked"),
        json.optBoolean("final"), json.optBoolean("pending"), json.optLong("count"),
        ranks("top"), ranks("rows"), json.optJSONObject("mine")?.let(::rank))
}

internal class GlobalBoard(private val app: FlickApp) {
    private val prefs = app.getSharedPreferences("global_board", Context.MODE_PRIVATE)
    private val work get() = WorkManager.getInstance(app)
    private val manager = app.getSystemService(NotificationManager::class.java)
    private val lock = Mutex()
    val profile = MutableStateFlow(if (prefs.contains("next")) GlobalProfile(
        prefs.getString("username", "")!!, prefs.getString("country", "")!!) else null)
    val removing = MutableStateFlow(prefs.getBoolean("removing", false))
    val revision = MutableStateFlow(0)
    val configured get() = app.circle.configured
    fun pending(today: LocalDate) = configured && prefs.uploadDue(today)

    // Circle membership keys are independent and disappear on leave. Use the same
    // credential scheme with a separate scope, never send a circle code to Global.
    private fun client(key: String = MembershipKey.read(prefs, GLOBAL)) =
        CircleRest(BuildConfig.SUPABASE_URL.trimEnd('/'), BuildConfig.SUPABASE_PUBLISHABLE_KEY, key, LocalDate.now())

    // Public requests use a session key, without creating a membership.
    private val visitorKey by lazy { UUID.randomUUID().toString() }
    suspend fun report(reference: String, reason: String, week: LocalDate?) = withContext(Dispatchers.IO) {
        if (week == null) client().report("global", reference, reason)
        else client(visitorKey).report("winner", reference, reason, week)
    }

    suspend fun winners(offset: Int) = withContext(Dispatchers.IO) {
        val rows = client(visitorKey).global("hall", JSONObject().put("page_offset", offset))
            .getJSONArray("winners")
        List(rows.length()) { index ->
            val row = rows.getJSONObject(index)
            WeeklyWinner(LocalDate.parse(row.getString("week")),
                if (row.isNull("name")) null else row.getString("name"),
                if (row.isNull("country")) null else row.getString("country"), if (row.isNull("ref")) "" else row.getString("ref"))
        }
    }

    suspend fun join(username: String, country: String) = withContext(Dispatchers.IO) {
        lock.withLock {
            check(configured && !removing.value && profile.value == null && country.isNotEmpty())
            val joined = client(MembershipKey.read(prefs, GLOBAL, create = true)).global("join", JSONObject()
                .put("display_name", username).put("country_code", country)).getString("joined")
            check(prefs.edit().putString("username", username).putString("country", country).putString("next", joined)
                .putString("joined", joined).remove("current").remove("previous").commit())
            profile.value = GlobalProfile(username, country)
            revision.value++
            schedule()
        }
    }

    fun queueProfileUpdate() {
        if (!configured) return
        val request = OneTimeWorkRequestBuilder<CircleWorker>()
            .setInputData(workDataOf("account" to GLOBAL, "profile" to true)).addTag(GLOBAL)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
        work.enqueueUniqueWork("global-profile", ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }

    suspend fun syncProfile() = withContext(Dispatchers.IO) {
        lock.withLock {
            if (!configured || profile.value == null) return@withLock
            val local = checkNotNull(app.preferences.state.value)
            val updated = GlobalProfile(local.username, local.countryCode)
            if (updated == profile.value || updated.country.isEmpty()) return@withLock
            client().global("profile", JSONObject().put("display_name", updated.name)
                .put("country_code", updated.country))
            check(prefs.edit().putString("username", updated.name).putString("country", updated.country)
                .remove("current").remove("previous").commit())
            profile.value = updated
            revision.value++
        }
    }

    private fun stopAlerts() {
        prefs.edit().remove("rankWeek").remove("rank").apply()
        work.cancelAllWorkByTag(ALERT)
        for (notification in manager.activeNotifications) {
            if (notification.tag == ALERT) manager.cancel(ALERT, notification.id)
        }
    }

    suspend fun leave() = withContext(Dispatchers.IO) {
        lock.withLock {
            // Persist the deletion intent before any network call. No uploads while offline.
            check(prefs.edit().remove("next").remove("username").remove("joined")
                .remove("current").remove("previous").putBoolean("removing", true).commit())
            removing.value = true
            profile.value = null
            work.cancelAllWorkByTag(GLOBAL)
            stopAlerts()
            schedule()
        }
    }

    suspend fun deleteMembership() = withContext(Dispatchers.IO) {
        lock.withLock {
            if (prefs.contains("device")) {
                check(configured)
                client().global("leave")
            }
            check(prefs.edit().clear().commit())
            profile.value = null
            removing.value = false
            work.cancelAllWorkByTag(GLOBAL)
            stopAlerts()
        }
    }

    private fun cacheKey(week: LocalDate) = if (week == utcWeek()) "current" else "previous"
    fun cached(week: LocalDate): GlobalPage? = runCatching {
        globalPage(JSONObject(prefs.getString(cacheKey(week), "")!!), 0)
    }.getOrNull()?.takeIf { it.week == week && (it.final || week == utcWeek()) }

    suspend fun load(week: LocalDate, offset: Int): GlobalPage = withContext(Dispatchers.IO) {
        val rest = client()
        val raw = rest.global("read", JSONObject().put("target_week", week.toString()).put("page_offset", offset))
        val page = globalPage(raw, offset)
        if (offset == 0 && !page.pending) lock.withLock {
            if (profile.value != null) prefs.edit().putString(cacheKey(week), raw.toString()).apply()
        }
        page
    }

    fun schedule(reset: Boolean = false) {
        if (!configured) return
        if (removing.value) {
            val removal = OneTimeWorkRequestBuilder<CircleWorker>()
                .setInputData(workDataOf("account" to GLOBAL))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
            work.enqueueUniqueWork(REMOVE, ExistingWorkPolicy.KEEP, removal)
            return
        }
        if (profile.value == null) return
        val next = LocalDate.parse(prefs.getString("next", null) ?: return)
        app.queueMidnight(GLOBAL, GLOBAL, next, reset)
        val first = LocalDate.parse(prefs.getString("joined", null) ?: return).weekStart()
        val last = prefs.getString("notified", null)?.let { LocalDate.parse(it).plusWeeks(1) }
        queueResult(maxOf(first, last ?: first, utcWeek().minusWeeks(1)))
    }

    private fun queueResult(week: LocalDate) {
        val now = ZonedDateTime.now()
        val ready = maxOf(now.toInstant(), week.cutoff()).atZone(now.zone)
        val due = when (ready.hour) {
            in 0..7 -> ready.toLocalDate().atTime(10, 0).atZone(now.zone)
            in 22..23 -> ready.toLocalDate().plusDays(1).atTime(10, 0).atZone(now.zone)
            else -> ready
        }
        val delay = Duration.between(now, due).toMillis()
        val request = OneTimeWorkRequestBuilder<WinnerWorker>()
            .setInputData(workDataOf("account" to GLOBAL, "week" to week.toString()))
            .setInitialDelay(delay, TimeUnit.MILLISECONDS).addTag(ALERT)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
        work.enqueueUniqueWork("$ALERT-$week", ExistingWorkPolicy.KEEP, request)
    }

    suspend fun sync() = withContext(Dispatchers.IO) {
        lock.withLock {
            if (!configured) return@withLock
            if (removing.value) {
                client().global("leave")
                check(prefs.edit().remove("device").remove("removing").commit())
                removing.value = false
                return@withLock
            }
            if (profile.value == null) return@withLock
            val today = LocalDate.now()
            if (!pending(today)) {
                schedule(reset = true)
                return@withLock
            }
            val rest = client()
            app.uploadCompleted(prefs, today, history = 10) { day, distance ->
                rest.global("submit", JSONObject().put("score_day", day.toString()).put("distance_um", distance))
            }
            revision.value++
            schedule()
        }
    }

    suspend fun changedRank(): Long? = lock.withLock {
        if (profile.value == null || !configured || removing.value) return@withLock null
        val week = utcWeek()
        val page = globalPage(client().global("read", JSONObject().put("target_week", week.toString())), 0)
        if (page.pending || page.week != week || page.final) return@withLock null
        val rank = page.mine?.rank ?: 0L
        val previous = if (prefs.getString("rankWeek", null) == week.toString()) prefs.getLong("rank",0) else 0
        prefs.edit().putLong("rank",rank).putString("rankWeek",week.toString()).apply()
        rank.takeIf { meaningfulRank(previous, rank) }
    }

    suspend fun announce(rawWeek: String) = withContext(Dispatchers.IO) {
        lock.withLock {
            val week = LocalDate.parse(rawWeek)
            if (profile.value == null || !configured ||
                week < LocalDate.parse(prefs.getString("joined", null)).weekStart() ||
                rawWeek <= prefs.getString("notified", "")!!) return@withLock true
            if (Instant.now() < week.cutoff()) return@withLock false
            val result = client().global("read", JSONObject().put("target_week", rawWeek))
            if (!result.optBoolean("final") || result.getString("week") != rawWeek) return@withLock false
            val rank = result.optJSONObject("mine")?.getLong("rank")
            // An unranked week is complete too. Avoid fetching it again on every restart.
            if (rank == null) check(prefs.edit().putString("notified", rawWeek).commit())
            else postGlobalResult(app, prefs, week, rank)
            queueResult(maxOf(week.plusWeeks(1), utcWeek().minusWeeks(1)))
            true
        }
    }
}

// Persist a delivery receipt before posting. A restart cannot replay an alert.
internal fun postGlobalResult(app: Context, prefs: android.content.SharedPreferences, week: LocalDate, rank: Long?,
                              now: ZonedDateTime = ZonedDateTime.now()) {
    val rawWeek = week.toString()
    if (rank == null || rank < 1 || !prefs.contains("next") ||
        rawWeek <= prefs.getString("notified", "")!! || now.toInstant() < week.cutoff()) return
    check(prefs.edit().putString("notified", rawWeek).commit())
    if (now.toInstant() >= week.cutoff().plusSeconds(86400)) return
    val notices = (app as? FlickApp)?.notices ?: NotificationCoordinator(app)
    if (notices.history.getString("included", null) == rawWeek) return
    notices.post(Notice.Global, Copy("Your global result", "You finished #$rank worldwide last week."), rawWeek, now)
}
