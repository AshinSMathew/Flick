package com.scrollmeter.app

import android.app.Application
import android.content.*
import android.os.Build
import com.scrollmeter.app.data.*
import com.scrollmeter.app.tracking.TrackingStatus
import java.time.Duration
import java.time.ZonedDateTime
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

class ScrollMeterApplication : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    lateinit var preferences: PreferencesManager
        private set
    lateinit var stats: ScrollStatsRepository
        private set
    lateinit var settings: StateFlow<Settings?>
        private set
    val preferenceError = MutableStateFlow<String?>(null)
    val trackingStatus = MutableStateFlow(TrackingStatus())
    private var midnight: Job? = null

    override fun onCreate() {
        super.onCreate()
        stats = ScrollStatsRepository(this, scope)
        preferences = PreferencesManager(this)
        settings = preferences.settings.retryWhen { cause, _ ->
            if (cause !is java.io.IOException) return@retryWhen false
            preferenceError.value = "Settings are temporarily unavailable. Scroll Meter will retry."
            emit(Settings(tracking = false))
            delay(2_000)
            true
        }.onEach { if (it.tracking || it.onboarded) preferenceError.value = null }
            .stateIn(scope, SharingStarted.Eagerly, null)
        val changes = IntentFilter().apply {
            addAction(Intent.ACTION_DATE_CHANGED)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) { updateDay() }
        }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(receiver, changes, RECEIVER_NOT_EXPORTED)
        else registerReceiver(receiver, changes)
        updateDay()
    }

    fun updateDay() {
        stats.refreshDay()
        midnight?.cancel()
        val now = ZonedDateTime.now()
        val next = now.toLocalDate().plusDays(1).atStartOfDay(now.zone)
        midnight = scope.launch {
            delay(Duration.between(now, next).toMillis().coerceAtLeast(1L))
            updateDay()
        }
    }

    fun edit(block: suspend PreferencesManager.() -> Unit) {
        scope.launch {
            try {
                preferences.block()
                preferenceError.value = null
            } catch (e: java.io.IOException) {
                preferenceError.value = "The setting could not be saved. Try again."
            }
        }
    }
}
