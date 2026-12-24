package `in`.ashinsabu.flick

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import `in`.ashinsabu.flick.journey.Route
import `in`.ashinsabu.flick.journey.extend
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*

private const val CHANNEL = "journey_arrivals"

internal suspend fun FlickApp.monitorJourney() {
    val manager = getSystemService(NotificationManager::class.java)
    val saved = preferences.state.filterNotNull().map { it.journeyRoute }.distinctUntilChanged()
        .map { it to Route.decode(it) }.flowOn(Dispatchers.Default)
    var previous: String? = null
    combine(saved, stats.lifetime.filterNotNull()) { state, total -> state to total }
        .collect { (state,total) ->
            val (raw,existing) = state
            val start = existing?.origin ?: Route.origin(raw)
            if (previous != start?.encode()) {
                manager.cancel(CHANNEL, 1)
                previous = start?.encode()
            }
            if (start == null || existing?.closed == true || (existing != null && total < existing.length)) return@collect
            val route = try {
                kotlinx.coroutines.withContext(Dispatchers.IO) {
                    (existing ?: Route(listOf(places.restore(start)))).extend(total, places)
                }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { return@collect }
            // Atomically reserve the arrival by advancing the persisted look-ahead.
            // The first plan (including migration or changing cities) is always silent.
            if (!preferences.saveJourney(route.encode(), expected = raw)) return@collect
            val arrivals = route.arrivalsFrom(existing,total)
            val city = arrivals.lastOrNull() ?: return@collect
            if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) return@collect
            if (!manager.areNotificationsEnabled()) return@collect
            manager.createNotificationChannel(NotificationChannel(CHANNEL, "Journey arrivals",
                NotificationManager.IMPORTANCE_DEFAULT))
            val open = PendingIntent.getActivity(this, 702, Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val notice = Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_limit_notification)
                .setContentTitle(if (arrivals.size == 1) "Your thumb reached " + city.name
                    else "Your thumb reached ${arrivals.size} cities")
                .setContentText(if (arrivals.size == 1) "Scroll Journey · Virtual stop in " + city.country
                    else "Scroll Journey · " + arrivals.joinToString { it.name })
                .setContentIntent(open).setAutoCancel(true)
                .setVisibility(Notification.VISIBILITY_PRIVATE).build()
            try { manager.notify(CHANNEL, 1, notice) } catch (_: SecurityException) { /* Permission revoked. */ }
        }
}
