package com.scrollmeter.app.tracking

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.*
import android.content.res.Configuration
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager
import com.scrollmeter.app.BuildConfig
import com.scrollmeter.app.ScrollMeterApplication
import com.scrollmeter.app.data.Settings
import com.scrollmeter.app.overlay.OverlayController
import com.scrollmeter.app.ui.MainActivity
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.combine

data class TrackingStatus(
    val connected: Boolean = false,
    val foreground: String? = null,
    val lastDelta: Long? = null,
    val lastPage: Pair<Int, Int>? = null,
    val method: String? = null,
    val accepted: Long = 0,
    val rejected: Long = 0,
    val viewportMicrometres: Long = 0,
    val overlayVisible: Boolean = false,
    val overlayError: Boolean = false,
    val limited: Boolean = false
)

class ScrollMeterAccessibilityService : AccessibilityService() {
    private val app get() = application as ScrollMeterApplication
    private val foreground = ForegroundTracker()
    private val engine = ScrollEngine()
    private var session: CoroutineScope? = null
    private var overlay: OverlayController? = null
    private var subscribed = false
    private var settings: Settings? = null
    private var screen = ScreenMeasurement(0, 0.0, null)
    private lateinit var display: DisplayMeasurement
    private var total = 0L
    private var currentTotal = 0L
    private var misses = 0
    private var lastSeen = 0L
    private var lastClockOffset: Long? = null
    private var settingsChangedAt = 0L

    private val screenEvents = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            foreground.reset(blockScrollRecovery = intent.action != Intent.ACTION_USER_PRESENT)
            changeContext()
            app.updateDay()
        }
    }

    override fun onServiceConnected() {
        stopSession()
        super.onServiceConnected()
        display = DisplayMeasurement(this)
        overlay = OverlayController(
            this, display,
            savePosition = { position -> app.edit { position(position) } },
            hide = { app.edit { widget(false) } },
            pause = { app.edit { tracking(false) } },
            open = { startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        )
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(screenEvents, filter, RECEIVER_NOT_EXPORTED)
        else registerReceiver(screenEvents, filter)
        subscribed = true
        app.trackingStatus.value = TrackingStatus(connected = true)
        app.updateDay()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        session = scope
        scope.launch {
            app.settings.collect { next ->
                val old = settings
                settings = next
                val measurementChanged = old?.tracking != next?.tracking || old?.apps != next?.apps ||
                    old?.calibration != next?.calibration
                if (measurementChanged) {
                    if (old != null) settingsChangedAt = SystemClock.uptimeMillis()
                    changeContext()
                } else render()
            }
        }
        scope.launch {
            combine(app.stats.rows, app.stats.day) { _, _ -> Unit }.collect { render() }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || session == null) return
        if (!unlocked()) {
            if (foreground.current != null) {
                foreground.reset(blockScrollRecovery = true)
                changeContext()
            }
            return
        }
        val pkg = event.packageName?.toString() ?: return
        val name = event.className?.toString().orEmpty()
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                // Ignore our own overlay and keyboard windows. System dialogs and
                // notification shade events suspend tracking until the app returns.
                if (pkg == packageName && name != MainActivity::class.java.name) return
                if (name == "android.widget.Toast" || isInputMethod(pkg)) return
                val previous = foreground.current
                foreground.window(pkg, event.windowId, event.eventTime)
                if (previous != foreground.current) changeContext()
            }

            AccessibilityEvent.TYPE_VIEW_SCROLLED -> {
                val prefs = settings ?: return
                if (!prefs.tracking || pkg !in prefs.apps || event.eventTime < settingsChangedAt) return
                val previous = foreground.current
                if (!foreground.scroll(pkg, event.windowId, event.eventTime)) return
                if (previous != foreground.current) changeContext()
                if (screen.viewportPx <= 0) return
                val sample = ScrollSample(
                    pkg, event.windowId, name, event.eventTime,
                    if (Build.VERSION.SDK_INT >= 28) event.scrollDeltaX.takeUnless { it == -1 } else null,
                    if (Build.VERSION.SDK_INT >= 28) event.scrollDeltaY.takeUnless { it == -1 } else null,
                    event.scrollX, event.scrollY, event.maxScrollY, event.fromIndex, event.toIndex, event.itemCount
                )
                val measurement = engine.measure(sample, screen)
                val status = app.trackingStatus.value
                if (measurement == null) {
                    misses++
                    if (BuildConfig.DEBUG || (misses >= 8 && !status.limited && lastSeen == 0L)) {
                        app.trackingStatus.value = status.copy(rejected = status.rejected + 1,
                            limited = status.limited || misses >= 8 && lastSeen == 0L)
                    }
                    return
                }

                misses = 0
                lastSeen = event.eventTime
                val now = System.currentTimeMillis()
                val offset = now - SystemClock.uptimeMillis()
                val stableClock = lastClockOffset?.let { kotlin.math.abs(it - offset) < 1_000 } ?: true
                lastClockOffset = offset
                val timestamp = if (stableClock) minOf(now, offset + event.eventTime) else now
                app.stats.accept(pkg, measurement, timestamp)
                app.trackingStatus.value = status.copy(
                    limited = false,
                    accepted = status.accepted + 1,
                    lastDelta = measurement.delta ?: status.lastDelta,
                    lastPage = measurement.transition ?: status.lastPage,
                    method = if (measurement.transition == null) "Pixels" else "Viewport transition"
                )
                render()
            }
        }
    }

    private fun isInputMethod(pkg: String): Boolean =
        getSystemService(InputMethodManager::class.java).enabledInputMethodList.any { it.packageName == pkg }

    private fun unlocked(): Boolean =
        getSystemService(PowerManager::class.java).isInteractive &&
            !getSystemService(KeyguardManager::class.java).isKeyguardLocked

    private fun changeContext() {
        engine.setForeground(null, -1)
        val target = foreground.current
        val prefs = settings
        if (prefs?.tracking == true && target != null && target.packageId in prefs.apps && unlocked()) {
            engine.setForeground(target.packageId, target.windowId)
        }
        misses = 0
        lastSeen = 0L
        screen = display.screen(prefs?.calibration)
        app.trackingStatus.value = app.trackingStatus.value.copy(
            foreground = target?.packageId, viewportMicrometres = screen.viewportMicrometres,
            lastDelta = null, lastPage = null, method = null, limited = false, overlayError = false
        )
        app.stats.requestFlush()
        render()
    }

    private fun render() {
        val prefs = settings
        val target = foreground.current
        val controller = overlay ?: return
        val visible = prefs?.tracking == true && prefs.widget && target != null &&
            target.packageId in prefs.apps && unlocked()
        if (visible && prefs != null && target != null) {
            total = 0
            currentTotal = 0
            val today = app.stats.day.value
            app.stats.rows.value.forEach { row ->
                if (row.date == today) {
                    total += row.total
                    if (row.packageId == target.packageId) currentTotal += row.total
                }
            }
            controller.show(prefs, SupportedApps.title(target.packageId), total, currentTotal)
        } else controller.remove()
        val status = app.trackingStatus.value
        app.trackingStatus.value = status.copy(overlayVisible = controller.visible,
            overlayError = visible && !controller.visible)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (session != null) changeContext()
    }

    override fun onInterrupt() {
        foreground.reset(blockScrollRecovery = false)
        if (session != null) changeContext()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        stopSession()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        stopSession()
        super.onDestroy()
    }

    private fun stopSession() {
        session?.cancel()
        session = null
        if (subscribed) unregisterReceiver(screenEvents)
        subscribed = false
        overlay?.remove()
        overlay = null
        settings = null
        settingsChangedAt = 0
        foreground.reset(blockScrollRecovery = false)
        engine.setForeground(null, -1)
        app.trackingStatus.value = TrackingStatus()
        app.stats.requestFlush()
    }
}
