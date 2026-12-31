package `in`.ashinsabu.flick

import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import androidx.work.*
import `in`.ashinsabu.flick.tracking.ScrollMeterAccessibilityService
import `in`.ashinsabu.flick.tracking.appName
import `in`.ashinsabu.flick.ui.dashboardData
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.time.*
import java.util.concurrent.TimeUnit

private const val CHECK = "tracking-check"
private const val GRACE_CHECK = "tracking-grace"

internal fun FlickApp.scheduleNotices(only: Slot? = null) {
    val work = WorkManager.getInstance(this)
    val now = ZonedDateTime.now()
    for (slot in Slot.entries) {
        if (only != null && only != slot) continue
        val due = slot.next(now)
        val request = OneTimeWorkRequestBuilder<NotificationWorker>()
            .apply {
                if (slot == Slot.Social) setConstraints(Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED).build())
            }
            .setInitialDelay(Duration.between(now, due).toMillis().coerceAtLeast(1), TimeUnit.MILLISECONDS)
            .setInputData(workDataOf("slot" to slot.name, "date" to due.toLocalDate().toString(),
                "zone" to due.zone.id)).build()
        work.enqueueUniqueWork("notice-$slot-${due.toInstant()}", ExistingWorkPolicy.KEEP, request)
    }
}

internal suspend fun FlickApp.watchTracking() = withContext(Dispatchers.IO) {
    val work = WorkManager.getInstance(this@watchTracking)
    combine(preferences.state.filterNotNull(), status) { settings, state ->
        settings.availability(state.connected, false)
    }.distinctUntilChanged().collectLatest { availability ->
        // A cold application starts with connected=false while Android binds the service.
        if (availability == Availability.Disabled) delay(1500)
        if (availability == Availability.Off) work.cancelUniqueWork(CHECK)
        else work.enqueueUniquePeriodicWork(CHECK, ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<NotificationWorker>(30, TimeUnit.MINUTES)
                .setInitialDelay(30, TimeUnit.MINUTES).build())
        checkTracking()
    }
}

private fun FlickApp.checkTracking() = synchronized(notices) {
    val config = preferences.state.value ?: return@synchronized
    val prefs = notices.history
    val service = ComponentName(this, ScrollMeterAccessibilityService::class.java)
    val enabled = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        .orEmpty().split(':').any { ComponentName.unflattenFromString(it) == service }
    val state = config.availability(status.value.connected, enabled)
    val now = System.currentTimeMillis()
    val since = prefs.getLong("since", 0)
    if (state == Availability.Connected || state == Availability.Off) {
        if (since != 0L) {
            notices.cancel(Notice.Tracking)
            prefs.edit().remove("since").remove("dismissed").apply()
            WorkManager.getInstance(this).cancelUniqueWork(GRACE_CHECK)
        }
    } else if (since == 0L || since > now) {
        prefs.edit().putLong("since", now).commit()
        WorkManager.getInstance(this).enqueueUniqueWork(GRACE_CHECK, ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<NotificationWorker>().setInitialDelay(GRACE, TimeUnit.MILLISECONDS).build())
    } else if (reminderDue(now, since, prefs.getLong("reminded",0), prefs.getBoolean("dismissed",false))) {
        val copy = when {
            state == Availability.Disconnected -> Copy("Tracking is disconnected",
                "Flick isn't measuring scrolls. Check Flick's connection in Accessibility.")
            prefs.getBoolean("alternate",false) -> Copy("Your scroll counter is off",
                "Turn on Flick in Accessibility to resume measuring your distance.")
            else -> Copy("Your scrolling insights are paused",
                "Enable Accessibility so Flick can measure your scrolling distance.")
        }
        if (notices.post(Notice.Tracking, copy))
            prefs.edit().putBoolean("alternate", !prefs.getBoolean("alternate",false)).apply()
    }
}

class NotificationWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val app = applicationContext as FlickApp
        val slot = inputData.getString("slot")?.let(Slot::valueOf)
        if (slot != null) app.scheduleNotices(slot)
        val settings = withTimeoutOrNull(15_000) { app.preferences.state.filterNotNull().first() }
            ?: return@withContext Result.retry()
        app.checkTracking()
        val now = ZonedDateTime.now()
        if (slot != null && settings.onboarding && now.zone.id == inputData.getString("zone") &&
            slot.current(now, inputData.getString("date"))) {
            if (slot == Slot.Social) app.socialUpdate(now)
            else app.summary(slot, now)
        }
        Result.success()
    }
}

private suspend fun FlickApp.summary(slot: Slot, now: ZonedDateTime) {
    val weekly = slot == Slot.Weekly
    val kind = if (weekly) Notice.Weekly else Notice.Daily
    if (!notices.eligible(kind, now)) return
    val day = now.toLocalDate()
    val snapshot = withContext(Dispatchers.Main) {
        refreshDay()
        stats.flush()
        if (stats.error.value) null else dashboardData(day, stats.rows.value, stats.todayRows.value,
            0, if (weekly) 1 else 0, stats.dayBaselines.value)
    } ?: return
    val copy = report(snapshot, weekly, notices.lastVariant) { id ->
        appName(id).takeUnless { it == id } ?: runCatching {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(id, 0)).toString()
        }.getOrNull()
    } ?: return
    val week = snapshot.week.first()
    val rank = if (weekly && global.profile.value != null && !global.removing.value && notices.enabled(Notice.Global))
        global.cached(week)?.takeIf { it.final && !it.pending }?.mine?.rank?.takeIf { it > 0 } else null
    val message = if (rank == null) copy else Copy(copy.title,
        "You recorded ${formatDistance(snapshot.weeklyDistance)} and finished #$rank worldwide last week.", "rank")
    if (slot.current(ZonedDateTime.now(), day.toString())) notices.post(kind, message, week.toString())
}
