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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*

private const val CHANNEL = "journey_arrivals"

internal suspend fun FlickApp.monitorJourney() {
    val destinations = preferences.state.filterNotNull().map { it.journeyRoute }
        .distinctUntilChanged().map { it to Route.decode(it) }.flowOn(Dispatchers.Default)
    val manager = getSystemService(NotificationManager::class.java)
    var lastRoute: String? = null
    combine(destinations, stats.lifetime.filterNotNull()) { trip, total -> trip to total }
        .collect { (trip,total) ->
            val (encoded,route) = trip
            if (lastRoute != encoded && (route == null || !route.progress(total).arrived)) {
                manager.cancel(CHANNEL, 1)
            }
            lastRoute = encoded
            if (route == null) return@collect
            // Reserve the arrival once, even across a restart or concurrent route change.
            if (!route.shouldNotify(total) ||
                !preferences.saveJourney(route.encode(sent = true), expected = encoded)) return@collect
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
                .setContentTitle("You’ve reached " + route.end.name + "!")
                .setContentText("Scroll Journey complete · " + formatDistance(route.length) + " from " + route.start.name)
                .setContentIntent(open).setAutoCancel(true).setOnlyAlertOnce(true)
                .setVisibility(Notification.VISIBILITY_PRIVATE).build()
            try { manager.notify(CHANNEL, 1, notice) } catch (_: SecurityException) { /* Permission revoked. */ }
        }
}
