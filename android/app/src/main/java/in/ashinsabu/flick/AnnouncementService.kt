package `in`.ashinsabu.flick

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import java.net.URL
import javax.net.ssl.HttpsURLConnection

internal const val ANNOUNCEMENTS = "announcements"
private const val TOPIC = "flick_announcements"
private const val TAG = "FlickAnnouncements"
private const val REMOTE_PAGE = "destination"
private const val MESSAGE_ID = "google.message_id"

internal fun Context.createAnnouncementsChannel() {
    getSystemService(NotificationManager::class.java).createNotificationChannel(
        NotificationChannel(ANNOUNCEMENTS, "Announcements", NotificationManager.IMPORTANCE_DEFAULT)
    )
}

internal fun Context.announcementsAllowed(): Boolean {
    val manager = getSystemService(NotificationManager::class.java)
    if (android.os.Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
        != android.content.pm.PackageManager.PERMISSION_GRANTED) return false
    return manager.areNotificationsEnabled() &&
        manager.getNotificationChannel(ANNOUNCEMENTS)?.importance != NotificationManager.IMPORTANCE_NONE
}

// Both the SDK's launcher intent and our foreground PendingIntent use this allowlist.
// Drop all other remote extras, including any that happen to match local routing keys.
internal fun Intent.announcementRoute(): Intent {
    if (!hasExtra(MESSAGE_ID) && !hasExtra(REMOTE_PAGE) && !hasExtra("google.c.a.c_id")) return this
    val page = getStringExtra(REMOTE_PAGE)
    return Intent().apply {
        putExtra(DESTINATION, when (page) {
            "history" -> 1
            "circle" -> 2
            "global" -> 3
            else -> 0
        })
        if (page == "journey") putExtra(JOURNEY_FOCUS, "distance")
    }
}

internal class AnnouncementRegistration(private val app: Context) {
    private var pending: String? = null
    private val prefs by lazy { app.getSharedPreferences("fcm_registration", Context.MODE_PRIVATE) }

    fun refresh(newToken: String? = null) {
        if (FirebaseApp.getApps(app).isEmpty()) return
        val messaging = FirebaseMessaging.getInstance()
        val allowed = app.announcementsAllowed()
        if (messaging.isAutoInitEnabled != allowed) messaging.isAutoInitEnabled = allowed
        if (!allowed) return
        if (newToken != null) subscribe(messaging, newToken)
        else messaging.token.addOnSuccessListener { token -> subscribe(messaging, token) }
            .addOnFailureListener { Log.w(TAG, "FCM registration unavailable") }
    }

    // Main-thread callbacks serialize token rotation with app start and permission changes.
    private fun subscribe(messaging: FirebaseMessaging, token: String) {
        if (!app.announcementsAllowed()) return
        // Explicit opt-in via adb. Release builds compile this branch out.
        if (BuildConfig.DEBUG && Log.isLoggable("FlickFCMToken", Log.VERBOSE)) {
            Log.v("FlickFCMToken", token)
        }
        val fingerprint = android.util.Base64.encodeToString(
            java.security.MessageDigest.getInstance("SHA-256").digest(token.toByteArray()),
            android.util.Base64.NO_WRAP
        )
        val key = "${BuildConfig.VERSION_CODE}:$fingerprint"
        if (pending == key || prefs.getString(TOPIC, null) == key) return
        pending = key
        messaging.subscribeToTopic(TOPIC).addOnCompleteListener { task ->
            if (pending != key) return@addOnCompleteListener
            pending = null
            if (task.isSuccessful) {
                prefs.edit().putString(TOPIC, key).apply()
                if (BuildConfig.DEBUG) Log.d(TAG, "Subscribed to $TOPIC")
            } else Log.w(TAG, "Announcement subscription pending a later retry")
        }
    }
}

class AnnouncementService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        val app = application as FlickApp
        android.os.Handler(mainLooper).post { app.announcements.refresh(token) }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        // Background Console messages are displayed by FCM and bypass this callback.
        val payload = message.notification
        val data = message.data
        val title = payload?.title ?: data["title"]
        val body = payload?.body ?: data["body"]
        if (title.isNullOrBlank() && body.isNullOrBlank()) return
        val id = message.messageId ?: java.util.UUID.randomUUID().toString()
        if (!announcementsAllowed() || !rememberAnnouncement(id)) return
        val image = (payload?.imageUrl?.toString() ?: data["image"])?.let(::announcementImage)
        showAnnouncement(id, title, body, data[REMOTE_PAGE], image)
    }
}

@Synchronized
internal fun Context.rememberAnnouncement(id: String): Boolean {
    val prefs = getSharedPreferences("fcm_delivery", Context.MODE_PRIVATE)
    val recent = prefs.getString("recent", null)?.lines().orEmpty()
    if (id in recent) return false
    return prefs.edit().putString("recent", (recent.takeLast(31) + id).joinToString("\n")).commit()
}

internal fun Context.showAnnouncement(id: String, title: String?, body: String?, page: String?, image: Bitmap?) {
    if (!announcementsAllowed()) return
    val intent = Intent(this, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        .setAction("flick.announcement.$id")
        .putExtra(MESSAGE_ID, id).putExtra(REMOTE_PAGE, page)
    val open = PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE)
    val style = if (image == null) Notification.BigTextStyle().bigText(body)
        else Notification.BigPictureStyle().bigPicture(image).setSummaryText(body)
    val notice = Notification.Builder(this, ANNOUNCEMENTS)
        .setSmallIcon(R.drawable.ic_notification_flick)
        .setColor(getColor(R.color.announcement_accent))
        .setContentTitle(title?.takeIf { it.isNotBlank() } ?: getString(R.string.app_name))
        .setContentText(body).setStyle(style).setContentIntent(open)
        .setVisibility(Notification.VISIBILITY_PRIVATE).setAutoCancel(true).setOnlyAlertOnce(true)
        .build()
    try {
        getSystemService(NotificationManager::class.java).notify("announcement:$id", 807, notice)
    } catch (_: SecurityException) {
        // Notification access changed while the image was loading.
    }
}

// Bound both compressed and decoded size. An unavailable image never blocks text delivery.
private fun announcementImage(source: String): Bitmap? {
    if (Uri.parse(source).scheme != "https") return null
    return try {
        val connection = URL(source).openConnection() as HttpsURLConnection
        try {
            connection.connectTimeout = 1500
            connection.readTimeout = 1500
            connection.instanceFollowRedirects = false
            val limit = 1024 * 1024
            if (connection.responseCode != 200 || connection.contentLength > limit) return null
            val bytes = connection.inputStream.use { input ->
                val buffer = java.io.ByteArrayOutputStream()
                val chunk = ByteArray(8192)
                val start = android.os.SystemClock.elapsedRealtime()
                while (true) {
                    val count = input.read(chunk)
                    if (count < 0) break
                    if (buffer.size() + count > limit || android.os.SystemClock.elapsedRealtime() - start > 2000) return null
                    buffer.write(chunk, 0, count)
                }
                buffer.toByteArray()
            }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth !in 1..4096 || bounds.outHeight !in 1..4096) return null
            bounds.inJustDecodeBounds = false
            while (maxOf(bounds.outWidth, bounds.outHeight) / bounds.inSampleSize.coerceAtLeast(1) > 1024)
                bounds.inSampleSize = bounds.inSampleSize.coerceAtLeast(1) * 2
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        } finally {
            connection.disconnect()
        }
    } catch (_: Exception) { null }
}
