package `in`.ashinsabu.flick

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import `in`.ashinsabu.flick.ui.LIME
import java.time.ZonedDateTime

internal const val DESTINATION = "flick.destination"
internal const val CIRCLE_KEY = "flick.circle"
internal const val REPORT_WEEK = "flick.report"
internal const val NOTICES = "notification_history"

internal class NotificationCoordinator(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)
    internal val history = context.getSharedPreferences(NOTICES, Context.MODE_PRIVATE)
    @Volatile var visibleTab: Int? = null
    val lastVariant get() = history.getString("variant", null)

    fun enabled(kind: Notice): Boolean {
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED) return false
        return manager.areNotificationsEnabled() &&
            manager.getNotificationChannel(kind.channel)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    fun cancel(kind: Notice) = manager.cancel(kind.channel, kind.id)

    fun eligible(kind: Notice, now: ZonedDateTime): Boolean {
        val today = now.toLocalDate().toString()
        val elapsed = now.toInstant().toEpochMilli() - history.getLong("last", 0)
        if (now.hour !in 8..21 || elapsed in 0 until GRACE || !enabled(kind)) return false
        if (kind == Notice.Tracking) return true
        if (visibleTab == kind.tab || kind == Notice.Daily && visibleTab == 1) return false
        val count = history.getInt("count.$today", 0)
        if (count >= 2 || kind != Notice.Journey && history.getString(kind.name, null) == today) return false
        if (kind == Notice.Journey) {
            val config = (context as? FlickApp)?.preferences?.state?.value ?: return false
            if (!config.journeyAlerts || history.getInt("journey.$today", 0) >= config.journeyLimit ||
                now.toInstant().toEpochMilli() - history.getLong("arrival", 0) < 4*60*60_000L) return false
        }
        return true
    }

    // Serialize the receipt and post across WorkManager, service and Journey callbacks.
    @Synchronized
    fun post(kind: Notice, copy: Copy, target: String? = null, now: ZonedDateTime = ZonedDateTime.now()): Boolean {
        if (!eligible(kind, now)) return false
        val tracking = kind == Notice.Tracking
        val day = now.toLocalDate()
        val stamp = now.toInstant().toEpochMilli()
        manager.createNotificationChannel(NotificationChannel(kind.channel, kind.label, NotificationManager.IMPORTANCE_DEFAULT))
        if (!enabled(kind)) return false
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val intent = if (tracking) Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS) else
            Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra(DESTINATION, kind.tab)
                when (kind) {
                    Notice.Global -> putExtra(RESULT_WEEK, target)
                    Notice.Circle -> putExtra(CIRCLE_KEY, target)
                    Notice.Journey -> putExtra(JOURNEY_FOCUS, target)
                    Notice.Weekly -> putExtra(REPORT_WEEK, target)
                    else -> Unit
                }
            }
        val open = PendingIntent.getActivity(context, kind.id, intent, flags)
        val builder = Notification.Builder(context, kind.channel)
            .setSmallIcon(R.drawable.ic_notification_flick).setColor(LIME)
            .setContentTitle(copy.title).setContentText(copy.body)
            .setStyle(Notification.BigTextStyle().bigText(copy.body))
            .setVisibility(Notification.VISIBILITY_PRIVATE).setAutoCancel(true).setContentIntent(open)
        if (tracking) {
            val dismiss = Intent(context, TrackingDismissed::class.java)
                .putExtra("since", history.getLong("since", 0))
            builder.setDeleteIntent(PendingIntent.getBroadcast(context, kind.id, dismiss, flags))
                .addAction(Notification.Action.Builder(null as android.graphics.drawable.Icon?, "Enable tracking", open).build())
        } else builder.setTimeoutAfter(DAY)
        val edit = history.edit().putLong("last", stamp)
        if (tracking) edit.putLong("reminded", stamp)
        else {
            edit.putString(kind.name, day.toString()).putInt("count.$day", history.getInt("count.$day",0)+1)
            if (kind == Notice.Daily) edit.putString("variant", copy.variant)
            if (kind == Notice.Weekly && copy.variant == "rank") edit.putString("included", target)
            if (kind == Notice.Journey) edit.putLong("arrival", stamp)
                .putInt("journey.$day", history.getInt("journey.$day",0)+1)
            history.all.keys.filter { (it.startsWith("count.") || it.startsWith("journey.")) &&
                it.substringAfter('.') < day.minusDays(7).toString() }.forEach { edit.remove(it) }
        }
        if (!edit.commit()) return false
        return try {
            manager.notify(kind.channel, kind.id, builder.build())
            true
        } catch (_: SecurityException) { false }
    }
}

class TrackingDismissed : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val notices = (context.applicationContext as FlickApp).notices
        synchronized(notices) {
            if (notices.history.getLong("since", 0) == intent.getLongExtra("since", -1))
                notices.history.edit().putBoolean("dismissed", true).apply()
        }
    }
}
