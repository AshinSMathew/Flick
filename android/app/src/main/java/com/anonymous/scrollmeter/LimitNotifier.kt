package com.anonymous.scrollmeter

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.anonymous.scrollmeter.data.LimitAlert
import com.anonymous.scrollmeter.data.LimitScope
import com.anonymous.scrollmeter.data.exceededLimits
import com.anonymous.scrollmeter.data.shouldPost
import java.time.Duration
import java.time.ZonedDateTime
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update

internal const val LIMIT_CHANNEL = "daily_distance_limits"

internal fun Context.limitNotificationsAllowed(): Boolean {
    val manager = getSystemService(NotificationManager::class.java)
    return manager.areNotificationsEnabled() &&
        manager.getNotificationChannel(LIMIT_CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
}

internal class LimitNotifier(private val app: ScrollMeterApp) {
    private val manager = app.getSystemService(NotificationManager::class.java)
    private val refresh = MutableStateFlow(0)

    fun refreshPermission() = refresh.update { it + 1 }

    suspend fun monitor() {
        manager.createNotificationChannel(NotificationChannel(
            LIMIT_CHANNEL, "Daily distance limits", NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Overall and per-app scrolling limits"
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        })
        // Observe the same local totals as the dashboard, even when the activity is closed.
        val active = mutableMapOf<LimitScope, LimitAlert>()
        val previous = manager.activeNotifications.filter { it.notification.channelId == LIMIT_CHANNEL }
            .mapNotNull { notice ->
                notice.tag?.let { LimitScope(it) } ?: LimitScope.legacy.getOrNull(notice.id - 701)
            }.toMutableSet()
        combine(app.today, app.preferences.state.filterNotNull(), app.stats.todayRows, refresh) {
                day, settings, rows, revision ->
            val enabled = settings.tracking && !settings.paused
            // Wait for Room before removing alerts left by a previous process.
            val reconcile = rows.isNotEmpty() || !enabled || settings.sentAlerts.isEmpty()
            Triple(exceededLimits(day, settings, rows), settings.sentAlerts, revision to reconcile)
        }.distinctUntilChanged().collect { (limits, sent, state) ->
            val allowed = app.limitNotificationsAllowed()
            val current = if (allowed) limits.associateBy { it.scope } else emptyMap()
            val posted = mutableListOf<LimitAlert>()
            for (scope in active.keys + current.keys + previous) {
                val alert = current[scope]
                if (alert == null) {
                    if (scope in active || (scope in previous && state.second)) {
                        manager.cancel(scope.packageId, 701)
                        if (scope in LimitScope.legacy) manager.cancel(scope.receiptId.toInt())
                        previous.remove(scope)
                    }
                    active.remove(scope)
                } else if (alert.shouldPost(sent, active[scope]) && post(alert)) {
                    active[scope] = alert
                    posted.add(alert)
                }
            }
            if (posted.isNotEmpty()) app.preferences.markSent(posted).join()
        }
    }

    private fun post(alert: LimitAlert): Boolean {
        if (Build.VERSION.SDK_INT >= 33 && app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED) return false
        val open = PendingIntent.getActivity(app, 0,
            Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val label = alert.scope.packageId?.let { id ->
            runCatching { app.packageManager.getApplicationInfo(id, 0).loadLabel(app.packageManager).toString() }
                .getOrDefault(alert.scope.label)
        } ?: "Overall"
        val message = "You reached your ${alert.metres} m daily limit."
        val now = ZonedDateTime.now()
        if (now.toLocalDate() != alert.day) return false
        val midnight = alert.day.plusDays(1).atStartOfDay(now.zone)
        val notification = Notification.Builder(app, LIMIT_CHANNEL)
            .setTimeoutAfter(Duration.between(now, midnight).toMillis().coerceAtLeast(1))
            .setSmallIcon(R.drawable.ic_limit_notification)
            .setContentTitle("$label limit reached")
            .setContentText(message)
            .setStyle(Notification.BigTextStyle().bigText(message))
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setColor(0xFFC6F135.toInt())
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        return try {
            manager.notify(alert.scope.packageId, 701, notification)
            true
        } catch (_: SecurityException) {
            // Android can revoke notification access between the check and post.
            false
        }
    }
}
