package `in`.ashinsabu.flick

import android.app.NotificationChannel
import android.app.NotificationManager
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

private val arrivalCategories = setOf("City", "Capital", "Town", "Municipality", "Village")

// A radius match is useful on the map, but is not evidence of arrival.
internal fun Discovery.arrived(total: Long) = status == "pending" && distance <= total && !near &&
    city.kind != "hamlet" && city.category in arrivalCategories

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
    var highWater = -1L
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
                        if (previous != null) notices.cancel(Notice.Journey)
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
                val crossed = milestone(highWater, total)
                highWater = maxOf(highWater, total)
                if (crossed != null && crossed > baseline && crossed > notices.history.getLong("milestone",0)) {
                    notices.history.edit().putLong("milestone",crossed).apply()
                    val title = if (crossed == 42_195_000_000L) "A marathon of scrolling" else "Look how far you've travelled"
                    notices.post(Notice.Journey, Copy(title,
                        "Your lifetime scrolling distance reached ${formatDistance(crossed)}."), "distance")
                }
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
                val reached = advanced.entries.filter { it.arrived(total) }
                val allowed = reached.isNotEmpty() && notices.eligible(Notice.Journey, java.time.ZonedDateTime.now())
                val (updated,batch) = advanced.reserve(total,System.currentTimeMillis(),
                    LocalDate.now().toString(),allowed,config.journeyLimit)
                if (updated === log) return@collect
                // Reserve before posting. A process death can silence one alert but cannot replay it.
                if (!store(updated,raw) || batch.isEmpty()) return@collect
                val encoded = requireNotNull(pendingWrite).first
                val event = reached.maxWith(compareBy<Discovery> { it.city.category != "Village" }
                    .thenBy { it.city.population })
                val posted = if (notices.post(Notice.Journey, Copy("Welcome to ${event.city.name}",
                    "Your virtual Scroll Journey reached ${event.city.name} at ${formatDistance(event.distance)}."),
                    event.key)) "posted" else "silent"
                val keys = batch.mapTo(hashSetOf()) { it.key }
                val final = updated.copy(entries=updated.entries.map {
                    if (it.key == event.key) it.copy(status=posted) else if (it.key in keys) it.copy(status="silent") else it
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
