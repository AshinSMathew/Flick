package `in`.ashinsabu.flick

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.os.Build
import `in`.ashinsabu.flick.journey.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.withContext
import java.time.LocalDate
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job

internal const val JOURNEY_FOCUS = "journey_discovery"
private const val CHANNEL = "journey_arrivals"

internal suspend fun FlickApp.monitorJourney() = withContext(Dispatchers.IO) {
    val manager = getSystemService(NotificationManager::class.java)
    // Keep the channel ID so Android retains existing mute and sound choices.
    manager.createNotificationChannel(NotificationChannel(CHANNEL, "Scroll Journey",
        NotificationManager.IMPORTANCE_DEFAULT))
    val router = BuildConfig.FLICK_OSRM_URL.takeIf { it.isNotEmpty() }?.let(::RoadRouter)
    val local = LocalRouter(RoadTiles()::load)
    var previous: City? = null
    var cachedRaw = ""
    var pendingWrite: Pair<String,Journal>? = null
    // Reuse immutable geometry when the preference collector observes our own commit.
    suspend fun store(log: Journal, expected: String): Boolean {
        val value = log.encode()
        if (!preferences.saveJourney(value,expected=expected)) {
            if (preferences.state.value?.journeyRoute == expected) throw java.io.IOException()
            return false
        }
        pendingWrite = value to log
        return true
    }
    var baseline = Long.MAX_VALUE
    var retryAt = 0L
    var skip = 0
    var backoff = 30000L
    // Schedule work only after a failure. A stationary cached route needs no timer.
    var handledRetry = roadRetry.value
    var wake: Job? = null
    val saved = preferences.state.filterNotNull().map { it.journeyRoute }.distinctUntilChanged()
    combine(saved, stats.lifetime.filterNotNull(), roadRetry) { raw,total,attempt -> Triple(raw,total,attempt) }
        .collect { (raw,total,attempt) ->
            if (attempt != handledRetry) {
                handledRetry = attempt
                roadRetryPending.value = false
                retryAt = 0L
                wake?.cancel()
            }
            try {
                if (raw != cachedRaw) {
                    val start = Route.origin(raw)
                    if (start != previous) {
                        roadRetryPending.value = false
                        if (previous != null) manager.cancel(CHANNEL,1)
                        wake?.cancel()
                        previous = start
                        baseline = total
                        retryAt = 0
                        skip = 0
                        backoff = 30000L
                        roadJournal.value = null
                    }
                    val restored = pendingWrite?.takeIf { it.first == raw }?.second
                        ?: start?.let { Journal.restore(raw,it) }
                    pendingWrite = null
                    roadJournal.value = restored
                    cachedRaw = raw
                    if (restored != null && (!raw.startsWith("#roads1\n") || "\n#log " !in raw)) {
                        cachedRaw = ""
                        store(restored,raw)
                        return@collect
                    }
                }
                val log = roadJournal.value ?: return@collect
                val path = log.route
                if (total < log.due) {
                    val ahead = if (router == null) 450_000_000L else 5*KM
                    if (path.length-total > ahead ||
                        android.os.SystemClock.elapsedRealtime() < retryAt) return@collect
                    roadRetryPending.value = false
                    val candidates = path.candidates(places).ifEmpty {
                        if (router == null) listOf(path.origin) else emptyList()
                    }
                    for (target in candidates.drop(skip).take(if (router == null) 1 else 3)) {
                        if (preferences.state.value?.journeyRoute != raw) return@collect
                        val leg = if (router == null) local.fetch(path,target) else router.fetch(path,target)
                        if (leg != null) {
                            val extended = log.append(leg,places,baseline)
                            if (store(extended,raw)) {
                                skip = 0
                                backoff = 30000L
                                retryAt = 0
                            }
                            return@collect
                        }
                        skip++
                    }
                    if (skip >= candidates.size) skip = 0
                    throw java.io.IOException("No connected road")
                }
                val config = preferences.state.value ?: return@collect
                val advanced = if (log.due > baseline) log else log.copy(entries=log.entries.map {
                    if (it.status == "pending" && it.distance <= baseline) it.copy(status="historical") else it
                })
                val allowed = config.journeyAlerts && manager.areNotificationsEnabled() &&
                    manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE &&
                    (Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                        == PackageManager.PERMISSION_GRANTED)
                val (updated,batch) = advanced.reserve(total,System.currentTimeMillis(),
                    LocalDate.now().toString(),allowed,config.journeyLimit)
                if (updated === log) return@collect
                // Reserve before posting. A process death can silence one alert but cannot replay it.
                if (!store(updated,raw) || batch.isEmpty()) return@collect
                val encoded = requireNotNull(pendingWrite).first
                val event = batch.maxWith(compareBy<Discovery> { !it.near }.thenBy { it.city.population })
                val posted = try {
                    val open = PendingIntent.getActivity(this@monitorJourney,702,
                        Intent(this@monitorJourney,MainActivity::class.java).putExtra(JOURNEY_FOCUS,event.key)
                            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
                    val action = if (event.near) "passed near" else "virtually reached"
                    val extra = if (batch.size > 1) " · ${batch.size} places" else ""
                    val logo = BitmapFactory.decodeResource(resources,R.mipmap.ic_launcher,
                        BitmapFactory.Options().apply { inSampleSize = 8 })
                    val notice = Notification.Builder(this@monitorJourney,CHANNEL)
                        .setSmallIcon(R.drawable.ic_notification_flick).setLargeIcon(logo)
                        .setContentTitle(if (event.near) "Look where your feed took you." else "No tickets required.")
                        .setContentText("At ${formatDistance(event.distance)}, your thumb $action ${event.city.name}.$extra")
                        .setContentIntent(open).setAutoCancel(true).setVisibility(Notification.VISIBILITY_PRIVATE).build()
                    manager.notify(CHANNEL,1,notice)
                    "posted"
                } catch (_: SecurityException) { "blocked" }
                val keys = batch.mapTo(hashSetOf()) { it.key }
                val final = updated.copy(entries=updated.entries.map {
                    if (it.key in keys) it.copy(status=posted) else it
                })
                store(final,encoded)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                roadRetryPending.value = true
                android.util.Log.w("ScrollJourney","Journey update failed (${e.javaClass.simpleName}). Lifetime distance retained.")
                retryAt = android.os.SystemClock.elapsedRealtime() + backoff
                val wait = backoff
                wake?.cancel()
                wake = launch {
                    delay(wait)
                    roadRetry.value++
                }
                backoff = (backoff*2).coerceAtMost(30*60_000L)
            }
        }
}
