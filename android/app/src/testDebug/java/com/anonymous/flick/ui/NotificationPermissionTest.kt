package `in`.ashinsabu.flick.ui

import android.Manifest.permission.POST_NOTIFICATIONS
import android.app.Activity
import android.app.Application
import `in`.ashinsabu.flick.NOTICES
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class NotificationPermissionTest {
    private fun launch() = Robolectric.buildActivity(Activity::class.java).setup().get()

    @Test fun freshInstallRequestsOnlyOnceEvenAfterDenial() {
        val first = launch()
        shadowOf(first.application).denyPermissions(POST_NOTIFICATIONS)
        assertTrue(first.claimNotificationRequest())
        assertFalse(first.claimNotificationRequest())
        shadowOf(first.application).denyPermissions(POST_NOTIFICATIONS)
        assertFalse(launch().claimNotificationRequest())
    }

    @Test fun existingInstallWithoutAPromptRecordGetsOneOpportunity() {
        val updated = launch()
        val history = updated.getSharedPreferences(NOTICES, Activity.MODE_PRIVATE)
        history.edit().putLong("last", 123L).apply()
        shadowOf(updated.application).denyPermissions(POST_NOTIFICATIONS)
        assertTrue(updated.claimNotificationRequest())
        shadowOf(updated.application).grantPermissions(POST_NOTIFICATIONS)
        assertFalse(launch().claimNotificationRequest())
        assertEquals(123L, history.getLong("last", 0))
    }

    @Test fun alreadyGrantedAndLaterRevokedStaysSilent() {
        val activity = launch()
        shadowOf(activity.application).grantPermissions(POST_NOTIFICATIONS)
        assertFalse(activity.claimNotificationRequest())
        shadowOf(activity.application).denyPermissions(POST_NOTIFICATIONS)
        assertFalse(launch().claimNotificationRequest())
    }

    @Test fun previousDenialFromDistanceLimitsIsRespectedAcrossUpdates() {
        val activity = launch()
        shadowOf(activity.application).denyPermissions(POST_NOTIFICATIONS)
        shadowOf(activity.packageManager).setShouldShowRequestPermissionRationale(POST_NOTIFICATIONS, true)
        assertFalse(activity.claimNotificationRequest())
        shadowOf(activity.packageManager).setShouldShowRequestPermissionRationale(POST_NOTIFICATIONS, false)
        assertFalse(launch().claimNotificationRequest())
    }

    @Test @Config(sdk = [32]) fun olderAndroidDoesNotConsumeThePrompt() {
        val activity = launch()
        assertFalse(activity.claimNotificationRequest())
        assertTrue(activity.getSharedPreferences(NOTICES, Activity.MODE_PRIVATE).all.isEmpty())
    }
}
