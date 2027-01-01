package `in`.ashinsabu.flick

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import androidx.test.core.app.ApplicationProvider
import com.google.firebase.messaging.RemoteMessage
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class AnnouncementTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val manager = app.getSystemService(NotificationManager::class.java)

    @Before fun setup() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        app.createAnnouncementsChannel()
    }

    @Test fun launcherExtrasUseOnlyAllowedPages() {
        for ((key, index) in mapOf("home" to 0, "history" to 1, "circle" to 2, "global" to 3,
            "journey" to 0, "settings" to 0, "https://invalid" to 0, null to 0)) {
            val route = Intent(Intent.ACTION_MAIN).putExtra("google.message_id", "123")
                .putExtra("destination", key).putExtra(RESULT_WEEK, "2026-12-20")
                .putExtra(CIRCLE_KEY, "private").putExtra(DESTINATION, 3).announcementRoute()
            assertEquals(index, route.getIntExtra(DESTINATION, -1))
            assertEquals(key == "journey", route.hasExtra(JOURNEY_FOCUS))
            assertFalse(route.hasExtra(RESULT_WEEK))
            assertFalse(route.hasExtra(CIRCLE_KEY))
        }
        val local = Intent().putExtra(DESTINATION, 2).putExtra(CIRCLE_KEY, "circle")
        assertSame(local, local.announcementRoute())
    }

    @Test fun foregroundConsolePayloadRendersOnceWithBrandedTap() {
        val service = Robolectric.buildService(AnnouncementService::class.java).create().get()
        val message = RemoteMessage(Bundle().apply {
            putString("google.message_id", "fcm-123")
            putString("gcm.n.e", "1")
            putString("gcm.n.title", "Remote title")
            putString("gcm.n.body", "Remote body")
            putString("destination", "global")
        })
        service.onMessageReceived(message)
        val notice = manager.activeNotifications.single().notification
        assertEquals(ANNOUNCEMENTS, notice.channelId)
        assertEquals("Announcements", manager.getNotificationChannel(notice.channelId).name)
        assertEquals(R.drawable.ic_notification_flick, notice.smallIcon.resId)
        assertEquals(`in`.ashinsabu.flick.ui.LIME, notice.color)
        assertEquals("Remote title", notice.extras.getString(Notification.EXTRA_TITLE))
        assertEquals("Remote body", notice.extras.getCharSequence(Notification.EXTRA_BIG_TEXT))
        assertTrue(notice.flags and Notification.FLAG_AUTO_CANCEL != 0)
        val open = shadowOf(notice.contentIntent).savedIntent
        assertEquals(MainActivity::class.java.name, open.component?.className)
        assertEquals(3, open.announcementRoute().getIntExtra(DESTINATION, -1))
        manager.cancelAll()
        service.onMessageReceived(message)
        assertTrue(manager.activeNotifications.isEmpty())
    }

    @Test fun dataOnlyImageAndIndependentIntents() {
        val service = Robolectric.buildService(AnnouncementService::class.java).create().get()
        service.onMessageReceived(RemoteMessage.Builder("test").setMessageId("one")
            .addData("body", "Text").addData("destination", "history").build())
        app.showAnnouncement("two", "Title", "Image", "journey",
            Bitmap.createBitmap(8,8,Bitmap.Config.ARGB_8888))
        val notices = manager.activeNotifications.associate { it.tag to it.notification }
        val first = notices.getValue("announcement:one")
        val second = notices.getValue("announcement:two")
        assertTrue(second.extras.containsKey(Notification.EXTRA_PICTURE))
        assertEquals(1,shadowOf(first.contentIntent).savedIntent.announcementRoute().getIntExtra(DESTINATION,-1))
        assertTrue(shadowOf(second.contentIntent).savedIntent.announcementRoute().hasExtra(JOURNEY_FOCUS))
    }

    @Test fun permissionAndChannelControlsWin() {
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        app.showAnnouncement("disabled", null, "body", null, null)
        assertTrue(manager.activeNotifications.isEmpty())
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val channel = manager.getNotificationChannel(ANNOUNCEMENTS)
        channel.importance = NotificationManager.IMPORTANCE_NONE
        manager.createNotificationChannel(channel)
        app.createAnnouncementsChannel()
        assertFalse(app.announcementsAllowed())
    }
}
