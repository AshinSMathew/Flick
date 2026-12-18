package com.anonymous.flick

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import androidx.room.Room
import com.anonymous.flick.data.Preferences
import com.anonymous.flick.data.FlickDatabase
import com.anonymous.flick.data.ScrollStatsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.mapNotNull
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

class FlickApp : Application() {
    internal val global by lazy { GlobalBoard(this) }
    internal val circle by lazy { FriendCircle(this) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    internal val limitNotifier by lazy { LimitNotifier(this) }
    val preferences by lazy { Preferences(this, scope) }
    val stats by lazy {
        val db = Room.databaseBuilder(this, FlickDatabase::class.java, "scroll_stats.db")
            .addMigrations(FlickDatabase.migration1To2, FlickDatabase.migration2To3).build()
        ScrollStatsRepository(db, scope).apply { selectDay(today.value.toString()) }
    }
    val status = MutableStateFlow(TrackingStatus())
    val today = MutableStateFlow(LocalDate.now())
    private var midnight: Job? = null

    override fun onCreate() {
        super.onCreate()
        scheduleUploads()
        scope.launch { limitNotifier.monitor() }
        scope.launch {
            val local = preferences.state.mapNotNull { settings ->
                settings?.let { GlobalProfile(it.username, it.countryCode) }
            }.distinctUntilChanged()
            combine(local, global.profile) { saved, member -> saved.takeIf { member != null && it != member && it.country.isNotEmpty() } }
                .collect { changed -> if (changed != null) global.queueProfileUpdate() }
        }
        listen(this, object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                refreshDay()
                if (intent.action != Intent.ACTION_SCREEN_ON) scheduleUploads(reset = true)
                scheduleMidnight()
            }
        }, Intent.ACTION_DATE_CHANGED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_SCREEN_ON)
        scheduleMidnight()
    }

    private fun scheduleUploads(reset: Boolean = false) {
        circle.schedule(reset)
        global.schedule(reset)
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
            scheduleUploads(reset = true)
        }
    }
}

fun listen(context: Context, receiver: BroadcastReceiver, vararg actions: String) {
    val filter = IntentFilter().apply { actions.forEach(::addAction) }
    if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
    else context.registerReceiver(receiver, filter)
}
