package `in`.ashinsabu.flick

import android.app.Application
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import `in`.ashinsabu.flick.data.DailyScrollStats
import `in`.ashinsabu.flick.data.Settings
import `in`.ashinsabu.flick.journey.*
import `in`.ashinsabu.flick.ui.dashboardData
import java.time.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34], application=Application::class)
class NotificationTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    @org.junit.Before fun grantNotifications() {
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
    }
    private val manager = app.getSystemService(NotificationManager::class.java)
    private val noon = ZonedDateTime.parse("2026-12-27T12:00:00+05:30[Asia/Kolkata]")
    private val today = noon.toLocalDate()
    private val copy = Copy("Title", "Body")
    private fun row(days: Long, distance: Long, id: String = "a") =
        DailyScrollStats(today.minusDays(days).toString(), id, distance, 0,0,0)

    @Test fun reportsRotateAndIgnoreEmptyDays() {
        val empty = dashboardData(today, emptyList(), emptyList(), 0)
        assertNull(report(empty, false, null) { it })
        assertNull(report(empty, true, null) { it })
        val data = dashboardData(today, emptyList(), listOf(row(0,3*KM),row(0,KM,"b")),0)
        val a = report(data,false,null) { "Instagram" }!!
        assertTrue(a.body.contains(formatDistance(4*KM)))
        val b = report(data,false,a.variant) { "Instagram" }!!
        assertNotEquals(a.title, b.title)
        assertTrue(report(data,false,b.variant) { "Instagram" }!!.body.contains("75%"))
    }

    @Test fun previousSundayThroughSaturdayOnly() {
        val rows = listOf(row(8,8*KM),row(7,KM),row(1,2*KM),row(0,15*KM))
        val data = dashboardData(today,rows,rows,0,1)
        assertEquals(3*KM,data.weeklyDistance)
        assertTrue(report(data,true,null) { "Instagram" }!!.body.contains(formatDistance(3*KM)))
    }

    @Test fun disablePaymentRestartPauseAndCooldown() {
        val config = Settings(onboarding=true, accessibilityConsent=true, apps=setOf("a"))
        assertEquals(Availability.Disabled,config.availability(false,false))
        assertEquals(Availability.Disconnected,config.availability(false,true))
        assertEquals(Availability.Connected,config.availability(true,true))
        assertEquals(Availability.Off,config.copy(paused=true).availability(false,false))
        assertEquals(Availability.Off,config.copy(tracking=false).availability(false,false))
        assertEquals(Availability.Off,config.copy(accessibilityConsent=false).availability(false,false))
        assertFalse(reminderDue(GRACE-1,0,0,false))
        assertTrue(reminderDue(GRACE,0,0,false))
        assertFalse(reminderDue(GRACE+DAY-1,0,GRACE,false))
        assertTrue(reminderDue(GRACE+DAY,0,GRACE,false))
        assertFalse(reminderDue(GRACE+DAY,0,GRACE,true))
    }

    @Test fun localSchedulesAndStaleWork() {
        assertEquals(today.plusWeeks(1).atTime(9,0),Slot.Weekly.next(noon).toLocalDateTime())
        assertEquals(today.atTime(20,30),Slot.Daily.next(noon).toLocalDateTime())
        assertFalse(Slot.Daily.current(noon.plusHours(9),today.minusDays(1).toString()))
        assertFalse(Slot.Weekly.current(noon,today.toString()))
        assertTrue(Slot.Weekly.current(noon.minusHours(3),today.toString()))
    }

    @Test fun onlySignificantRankChangesAndRealGrowth() {
        assertFalse(meaningfulRank(0,128))
        assertFalse(meaningfulRank(128,129))
        assertTrue(meaningfulRank(165,128))
        assertNull(circleChange("a",-1,3,0,1,false))
        assertNull(circleChange("a",3,3,1,2,false))
        assertEquals(2,circleChange("a",3,3,3,1,false)?.priority)
        assertEquals(3,circleChange("a",3,4,3,1,false)?.priority)
    }

    @Test fun onlyReachedSettlementsAreEligible() {
        val town = City("Kollam","India","Kerala","",Point(8.89,76.61),0,kind="city")
        val event = Discovery(town,5*KM,false)
        assertTrue(event.arrived(5*KM))
        assertFalse(event.arrived(5*KM-1))
        assertFalse(event.copy(near=true).arrived(6*KM))
        assertFalse(event.copy(status="historical").arrived(6*KM))
        assertFalse(event.copy(city=town.copy(kind="suburb")).arrived(6*KM))
    }

    @Test fun crossingOnlyNoCatchUp() {
        assertNull(milestone(-1,45*KM))
        assertNull(milestone(45*KM,46*KM))
        assertEquals(42_195_000_000L,milestone(42*KM,43*KM))
        assertEquals(100*KM,milestone(99*KM,100*KM))
        assertNull(milestone(100*KM,100*KM))
    }

    @Test fun deliveryHistoryNavigationAndQuietHours() {
        val coordinator = NotificationCoordinator(app)
        assertFalse(coordinator.post(Notice.Daily,copy,now=noon.withHour(7)))
        assertFalse(coordinator.post(Notice.Daily,copy,now=noon.withHour(22)))
        coordinator.visibleTab = 2
        assertFalse(coordinator.post(Notice.Circle,copy,"member",noon))
        coordinator.visibleTab = null
        assertTrue(coordinator.post(Notice.Circle,copy,"member",noon))
        val open = shadowOf(manager.activeNotifications.single().notification.contentIntent).savedIntent
        assertEquals("member",open.getStringExtra(CIRCLE_KEY))
        assertEquals(2,open.getIntExtra(DESTINATION,-1))
        assertFalse(coordinator.post(Notice.Daily,copy,now=noon))
        val restarted = NotificationCoordinator(app)
        assertFalse(restarted.post(Notice.Circle,copy,"other",noon.plusHours(1)))
        assertTrue(restarted.post(Notice.Weekly,copy,"week",noon.plusHours(1)))
        assertFalse(restarted.post(Notice.Daily,copy,now=noon.plusHours(2)))
        assertTrue(restarted.post(Notice.Tracking,copy,now=noon.plusHours(2)))
        val reminder = manager.activeNotifications.single { it.id == Notice.Tracking.id }.notification
        assertEquals(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS,
            shadowOf(reminder.actions.single().actionIntent).savedIntent.action)
        restarted.cancel(Notice.Tracking)
        assertEquals(2,manager.activeNotifications.size)
    }

    @Test fun channelMuteIsRespected() {
        val kind = Notice.Daily
        manager.createNotificationChannel(android.app.NotificationChannel(kind.channel,
            kind.label, NotificationManager.IMPORTANCE_NONE))
        assertFalse(NotificationCoordinator(app).post(kind, copy, now=noon))
        assertEquals(NotificationManager.IMPORTANCE_NONE, manager.getNotificationChannel(kind.channel).importance)
    }

    @Test fun oldGlobalResultsStaySilentAfterRestart() {
        val prefs = app.getSharedPreferences("old-result", android.content.Context.MODE_PRIVATE)
        val week = today.minusWeeks(2)
        prefs.edit().putString("next", week.toString()).commit()
        postGlobalResult(app, prefs, week, 42L, noon)
        assertTrue(manager.activeNotifications.isEmpty())
        assertEquals(week.toString(),prefs.getString("notified",null))
    }

    @Test fun deniedPermissionBlocksDelivery() {
        shadowOf(app).denyPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        assertFalse(NotificationCoordinator(app).post(Notice.Daily,copy,now=noon))
        assertTrue(manager.activeNotifications.isEmpty())
    }
}
