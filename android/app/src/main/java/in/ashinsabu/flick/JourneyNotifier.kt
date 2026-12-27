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
import kotlin.random.Random

internal const val JOURNEY_FOCUS = "journey_discovery"
private const val CHANNEL = "journey_arrivals"

private data class Saved(val raw: String, val route: Route?, val journal: Journal?)

internal suspend fun FlickApp.monitorJourney() = withContext(Dispatchers.IO) {
    val manager = getSystemService(NotificationManager::class.java)
    // Keep the channel ID so Android retains existing mute and sound choices.
    manager.createNotificationChannel(NotificationChannel(CHANNEL, "Scroll Journey",
        NotificationManager.IMPORTANCE_DEFAULT))
    val saved = preferences.state.filterNotNull().map { it.journeyRoute }.distinctUntilChanged()
        .map { raw ->
            val route = Route.decode(raw)
            Saved(raw,route,route?.let { Journal.parse(raw,it) })
        }
    var previous: City? = null
    combine(saved, stats.lifetime.filterNotNull()) { state,total -> state to total }
        .collect { (state,total) ->
            val (raw,existing,log) = state
            val start = existing?.origin ?: Route.origin(raw)
            if (previous != null && start != previous) manager.cancel(CHANNEL,1)
            previous = start
            if (start == null) return@collect
            if (log != null && total < log.due &&
                (log.route.closed || total < log.route.offsets[log.route.stops.lastIndex-1])) return@collect
            try {
                val route = existing ?: Route(listOf(places.restore(start)), Random.nextLong())
                val advanced = (log ?: Journal(route,emptyList())).advance(total,places,log == null)
                val config = preferences.state.value ?: return@collect
                val allowed = config.journeyAlerts && manager.areNotificationsEnabled() &&
                    manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE &&
                    (Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                        == PackageManager.PERMISSION_GRANTED)
                val (updated,batch) = advanced.reserve(total,System.currentTimeMillis(),
                    LocalDate.now().toString(),allowed,config.journeyLimit)
                if (updated === log) return@collect
                val encoded = updated.encode()
                // Reserve before posting. A process death can silence one alert but cannot replay it.
                if (!preferences.saveJourney(encoded,expected=raw) || batch.isEmpty()) return@collect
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
                preferences.saveJourney(final.encode(),expected=encoded)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                android.util.Log.w("ScrollJourney","Journey update unavailable. Lifetime distance retained.")
                kotlinx.coroutines.delay(30_000)
            }
        }
}
