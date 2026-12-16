package com.anonymous.scrollmeter

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import androidx.room.Room
import com.anonymous.scrollmeter.data.Preferences
import com.anonymous.scrollmeter.data.ScrollMeterDatabase
import com.anonymous.scrollmeter.data.ScrollStatsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.LocalDate
import java.time.ZonedDateTime

data class TrackingStatus(
    val connected: Boolean = false,
    val foreground: String? = null,
    val overlayVisible: Boolean = false,
    val limited: Boolean = false,
    val overlayError: Boolean = false,
    val accepted: Long = 0,
    val rejected: Long = 0,
    val delta: Long? = null,
    val page: Pair<Int, Int>? = null,
    val method: String? = null,
    val height: Long? = null,
)

class ScrollMeterApp : Application() {
    internal val circle by lazy { FriendCircle(this) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    internal val updates by lazy { com.anonymous.scrollmeter.updates.Updates(this, scope) }
    internal val limitNotifier by lazy { LimitNotifier(this) }
    val preferences by lazy { Preferences(this, scope) }
    val stats by lazy {
        val db = Room.databaseBuilder(this, ScrollMeterDatabase::class.java, "scroll_stats.db")
            .addMigrations(ScrollMeterDatabase.migration1To2, ScrollMeterDatabase.migration2To3).build()
        ScrollStatsRepository(db, scope).apply { selectDay(today.value.toString()) }
    }
    val status = MutableStateFlow(TrackingStatus())
    val today = MutableStateFlow(LocalDate.now())
    private var midnight: Job? = null

    override fun onCreate() {
        super.onCreate()
        circle.schedule()
        scope.launch { limitNotifier.monitor() }
        listen(this, object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                refreshDay()
                if (intent.action != Intent.ACTION_SCREEN_ON) circle.schedule(reset = true)
                scheduleMidnight()
            }
        }, Intent.ACTION_DATE_CHANGED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_SCREEN_ON)
        scheduleMidnight()
    }

    private fun scheduleMidnight() {
        midnight?.cancel()
        val now = ZonedDateTime.now()
        val next = now.toLocalDate().plusDays(1).atStartOfDay(now.zone)
        midnight = scope.launch {
            delay(Duration.between(now, next).toMillis().coerceAtLeast(1))
            refreshDay()
            scheduleMidnight()
        }
    }

    fun refreshDay() {
        val day = LocalDate.now()
        if (day != today.value) {
            today.value = day
            stats.selectDay(day.toString())
            circle.schedule(reset = true)
        }
    }
}

fun listen(context: Context, receiver: BroadcastReceiver, vararg actions: String) {
    val filter = IntentFilter().apply { actions.forEach(::addAction) }
    if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
    else context.registerReceiver(receiver, filter)
}
