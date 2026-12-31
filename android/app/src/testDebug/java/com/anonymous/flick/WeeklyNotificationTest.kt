package `in`.ashinsabu.flick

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

    @Test fun roomUpgradePreservesRowsAndSupportsDeletion() = kotlinx.coroutines.runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val config = androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration.builder(context)
            .callback(object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(1) {
                override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                    db.execSQL("CREATE TABLE DailyScrollStats (date TEXT, total INTEGER)")
                    db.execSQL("INSERT INTO DailyScrollStats VALUES ('2026-12-18', 123)")
                }
                override fun onUpgrade(db: androidx.sqlite.db.SupportSQLiteDatabase, old: Int, new: Int) = Unit
            }).build()
        androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory().create(config).use { helper ->
            val db = helper.writableDatabase
            `in`.ashinsabu.flick.data.FlickDatabase.migration1To2.migrate(db)
            db.execSQL("INSERT INTO PreviousDistance VALUES (1, 456)")
            `in`.ashinsabu.flick.data.FlickDatabase.migration2To3.migrate(db)
            db.execSQL("INSERT INTO ClosedDay VALUES ('2026-12-12', 456)")
            `in`.ashinsabu.flick.data.FlickDatabase.migration3To4.migrate(db)
            db.query("SELECT total FROM LifetimeDistance").use {
                assertTrue(it.moveToFirst())
                assertEquals(579L, it.getLong(0))
            }
            db.query("SELECT total FROM DailyScrollStats UNION ALL SELECT total FROM PreviousDistance").use {
                assertTrue(it.moveToFirst())
                assertEquals(123L, it.getLong(0))
                assertTrue(it.moveToNext())
                assertEquals(456L, it.getLong(0))
            }
        }
        val db = androidx.room.Room.inMemoryDatabaseBuilder(context,
            `in`.ashinsabu.flick.data.FlickDatabase::class.java).build()
        try {
            val owner = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined)
            val stats = `in`.ashinsabu.flick.data.ScrollStatsRepository(db, owner)
            val day = LocalDate.now().minusDays(1)
            stats.record(day.toString(), "sample", 150L, false, 1L)
            assertEquals(150L, stats.completedTotal(day))
            val old = LocalDate.now().minusWeeks(2)
            stats.record(old.toString(), "older", 55L, true, 1L)
            stats.flush()
            stats.selectDay(LocalDate.now().toString())
            stats.flush()
            assertEquals(205L, stats.lifetime.value)
            assertEquals(205L, db.stats().lifetime())
            val restarted = `in`.ashinsabu.flick.data.ScrollStatsRepository(db, owner)
            restarted.flush()
            assertEquals(205L, restarted.lifetime.value)
            db.openHelper.writableDatabase.execSQL("DELETE FROM LifetimeDistance")
            val repaired = `in`.ashinsabu.flick.data.ScrollStatsRepository(db, owner)
            repaired.flush()
            assertEquals(205L, repaired.lifetime.value)
            repaired.record(LocalDate.now().toString(), "another.app", 90L, false, 3L)
            repaired.flush()
            repaired.flush()
            assertEquals(295L, db.stats().lifetime())
            stats.clearHistory()
            assertEquals(0L, stats.lifetime.value)
            assertEquals(0L, stats.completedTotal(day))
        } finally { db.close() }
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
        shadowOf(app as Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val manager = app.getSystemService(NotificationManager::class.java)
        val prefs = app.getSharedPreferences("test-alert", Context.MODE_PRIVATE)
        val week = utcWeek().minusWeeks(2)
        val noon = week.plusDays(9).atTime(12,0).atZone(java.time.ZoneOffset.UTC)
        postGlobalResult(app, prefs, week, 128L, noon)
        assertTrue(manager.activeNotifications.isEmpty())
        prefs.edit().putString("next", week.toString()).commit()
        postGlobalResult(app, prefs, utcWeek(), 128L)
        postGlobalResult(app, prefs, week, null)
        assertTrue(manager.activeNotifications.isEmpty())
        postGlobalResult(app, prefs, week, 128L, noon)
        val notification = manager.activeNotifications.single().notification
        assertTrue(notification.extras.getString(android.app.Notification.EXTRA_TEXT)!!.contains("#128"))
        val intent = shadowOf(notification.contentIntent).savedIntent
        assertEquals(MainActivity::class.java.name,intent.component!!.className)
        assertEquals(week.toString(),intent.getStringExtra(RESULT_WEEK))
        manager.cancelAll()
        postGlobalResult(app,app.getSharedPreferences("test-alert",Context.MODE_PRIVATE), week, 128L, noon)
        assertTrue(manager.activeNotifications.isEmpty())
    }
}
