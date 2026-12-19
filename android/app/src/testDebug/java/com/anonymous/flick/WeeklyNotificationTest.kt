package com.anonymous.flick

import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.net.NetworkCapabilities
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetwork
import org.robolectric.shadows.ShadowNetworkCapabilities
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[34], application=Application::class)
class WeeklyNotificationTest {
    @Test fun offlineMidnightUploadsOnlyCompletedDaysWhenInternetReturns() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val yesterday = LocalDate.parse("2026-12-19")
        var day = yesterday
        val accounts = listOf("circle-a", "circle-b", "global").map {
            app.getSharedPreferences(it, Context.MODE_PRIVATE).apply {
                edit().putString("next", yesterday.toString()).commit()
            }
        }
        val wifi = ShadowNetwork.newInstance(1)
        val mobile = ShadowNetwork.newInstance(2)
        val portal = ShadowNetworkCapabilities.newInstance()
        shadowOf(portal).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        val online = ShadowNetworkCapabilities.newInstance()
        shadowOf(online).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        shadowOf(online).addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        val uploads = mutableListOf<Pair<LocalDate, Long>>()
        var connections = 0
        val callback = UploadConnectivity {
            connections++
            accounts.filter { it.uploadDue(day) }.forEach { prefs ->
                kotlinx.coroutines.runBlocking {
                    replayCompleted(prefs, day, 7, { 1234L }) { date, total -> uploads.add(date to total) }
                }
            }
        }
        callback.onCapabilitiesChanged(mobile, online)
        callback.onLost(mobile)
        day = yesterday.plusDays(1)
        callback.onCapabilitiesChanged(wifi, portal)
        assertTrue(uploads.isEmpty())
        callback.onCapabilitiesChanged(wifi, online)
        callback.onCapabilitiesChanged(wifi, online)
        assertEquals(2, connections)
        assertEquals(List(3) { yesterday to 1234L }, uploads)
        callback.onLost(wifi)
        callback.onCapabilitiesChanged(mobile, online)
        assertEquals(3, connections)
        assertEquals(3, uploads.size)
        assertTrue(accounts.none { it.uploadDue(day) })
    }

    @Test fun resumesInterruptedUploads() = kotlinx.coroutines.runBlocking {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val start = java.time.LocalDate.parse("2026-12-19")
        val today = start.plusDays(2)
        val prefs = app.getSharedPreferences("retry", Context.MODE_PRIVATE)
        prefs.edit().putString("next", start.toString()).commit()
        val attempts = mutableListOf<java.time.LocalDate>()
        try {
            replayCompleted(prefs, today, 10, { 10L }) { day, _ ->
                attempts.add(day)
                if (day != start) throw java.io.IOException()
            }
            fail("Expected an interrupted upload")
        } catch (_: java.io.IOException) {
            assertEquals(start.plusDays(1).toString(), prefs.getString("next", null))
        }
        replayCompleted(app.getSharedPreferences("retry", Context.MODE_PRIVATE), today, 10, { 10L }) { day, _ ->
            attempts.add(day)
        }
        assertEquals(listOf(start, start.plusDays(1), start.plusDays(1)), attempts)
        assertEquals(today.toString(), prefs.getString("next", null))
    }

    @Test fun deliversCompletedWeekOnlyOnceAndDeepLinksToIt() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val manager = app.getSystemService(NotificationManager::class.java)
        val prefs = app.getSharedPreferences("test-alert", Context.MODE_PRIVATE)
        val week = utcWeek().minusWeeks(2)
        postGlobalResult(app, prefs, week, 128L)
        assertTrue(manager.activeNotifications.isEmpty())
        prefs.edit().putString("next", week.toString()).commit()
        postGlobalResult(app, prefs, utcWeek(), 128L)
        postGlobalResult(app, prefs, week, null)
        assertTrue(manager.activeNotifications.isEmpty())
        postGlobalResult(app, prefs, week, 128L)
        val notification = manager.activeNotifications.single().notification
        assertTrue(notification.extras.getString(android.app.Notification.EXTRA_TEXT)!!.contains("#128"))
        val intent = shadowOf(notification.contentIntent).savedIntent
        assertEquals(MainActivity::class.java.name,intent.component!!.className)
        assertEquals(week.toString(),intent.getStringExtra(RESULT_WEEK))
        manager.cancelAll()
        postGlobalResult(app,app.getSharedPreferences("test-alert",Context.MODE_PRIVATE), week, 128L)
        assertTrue(manager.activeNotifications.isEmpty())
    }
}
