package `in`.ashinsabu.flick.tracking

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings.Secure
import android.util.Log
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import `in`.ashinsabu.flick.MainActivity
import `in`.ashinsabu.flick.FlickApp
import `in`.ashinsabu.flick.TrackingStatus
import `in`.ashinsabu.flick.data.Settings
import `in`.ashinsabu.flick.listen
import `in`.ashinsabu.flick.localDay
import `in`.ashinsabu.flick.overlay.OverlayController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

open class FlickAccessibilityService : AccessibilityService() {
    private val app get() = application as FlickApp
    private val wm by lazy { getSystemService(WindowManager::class.java) }
    private val detector = ScrollDetector()
    private var settleJob: Job? = null
    private var overlayCheck: Job? = null
    private var scope: CoroutineScope? = null
    private var widget: OverlayController? = null
    private var prefs: Settings? = null
    private lateinit var display: DisplayInfo
    private var foreground: String? = null
    private var window = -1
    private var pane: String? = null
    private var awaitFirstWindow = true
    private var rejectedInContext = 0
    private var acceptedInContext = false
    private var windowEventTime = 0L
    private var rows = emptyList<`in`.ashinsabu.flick.data.DailyScrollStats>()
    private var failedOverlay = false

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_OFF) {
                changeWindow(null, -1, null)
                awaitFirstWindow = false
                windowEventTime = SystemClock.uptimeMillis()
            } else if (eligibleScreen()) {
                awaitFirstWindow = foreground == null
            }
            app.refreshDay()
            render()
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        if (scope != null) return
        display = measureDisplay(this, wm)
        awaitFirstWindow = true
        widget = OverlayController(this, wm,
            detached = ::scheduleOverlayCheck,
            moved = { x, y -> app.preferences.position(x, y) },
            pause = {
                prefs?.let { settings ->
                    val next = settings.copy(paused = !settings.paused)
                    updatePreferences(next)
                    app.preferences.pause(next.paused)
                }
            },
            open = {
                changeWindow(null, -1, null)
                render()
                try {
                    startActivity(Intent(this, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
                } catch (failure: android.content.ActivityNotFoundException) {
                    Log.w("Flick", "Could not open the dashboard")
                } catch (failure: SecurityException) {
                    Log.w("Flick", "Android blocked opening the dashboard")
                }
            },
        )
        listen(this, screen, Intent.ACTION_SCREEN_OFF, Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT)
        app.status.value = TrackingStatus(connected = true)
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).also { owner ->
            owner.launch {
                app.preferences.state.collect(::updatePreferences)
            }
            owner.launch {
                app.stats.todayRows.collect {
                    rows = it
                    render()
                }
            }
        }
    }

    private fun updatePreferences(settings: Settings?) {
        val previous = prefs
        prefs = settings
        if (previous?.accessibilityConsent != settings?.accessibilityConsent || previous?.tracking != settings?.tracking || previous?.paused != settings?.paused ||
            previous?.apps != settings?.apps
        ) {
            resetSwipe()
            rejectedInContext = 0
            acceptedInContext = false
            if (previous != null) windowEventTime = SystemClock.uptimeMillis()
            app.stats.flushSoon()
        }
        if (previous != settings) failedOverlay = false
        render()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || scope == null || event.eventTime < windowEventTime) return
        if (prefs?.accessibilityConsent != true || prefs?.tracking != true || prefs?.onboarding != true) return
        if (!eligibleScreen()) {
            changeWindow(null, -1, null)
            awaitFirstWindow = true
            render()
            return
        }
        val id = event.packageName?.toString() ?: return
        val className = event.className?.toString().orEmpty()
        if (sensitiveWindow(id, className) || event.isPassword) {
            changeWindow(null, -1, null)
            awaitFirstWindow = true
            render()
            return
        }
        if (id == packageName && className != MainActivity::class.java.name) return

        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val keyboard = ComponentName.unflattenFromString(
                Secure.getString(contentResolver, Secure.DEFAULT_INPUT_METHOD).orEmpty()
            )?.packageName
            if (id == keyboard || className.endsWith("Dialog")) {
                changeWindow(null, -1, null)
                awaitFirstWindow = true
                render()
                return
            }
            // Temporary windows can disappear without a matching app window event.
            // Preserve both the swipe in progress and its original event timestamp.
            if (isTemporaryWindow(id, className, keyboard)) {
                if (foreground != null && widget?.visible != true) scheduleOverlayCheck()
                return
            }
            windowEventTime = event.eventTime
            awaitFirstWindow = prefs == null || id == "com.android.systemui"
            changeWindow(id.takeIf { it in prefs?.apps.orEmpty() }, event.windowId, className)
            render()
            return
        }
        if (id !in prefs?.apps.orEmpty()) return
        val pager = isPager(id, className, event.maxScrollX, event.maxScrollY, pane)
        val selected = event.eventType == AccessibilityEvent.TYPE_VIEW_SELECTED
        if (selected) {
            if (!pager || event.currentItemIndex < 0) return
        } else if (event.eventType != AccessibilityEvent.TYPE_VIEW_SCROLLED) return
        val settings = prefs ?: return
        if (id !in settings.apps || !settings.onboarding) return
        // Returning from the shade can replace the app window without a
        // corresponding window-state event. Only a selected app can recover it.
        if (awaitFirstWindow || (foreground == id && window != event.windowId)) {
            awaitFirstWindow = false
            changeWindow(id, event.windowId, pane.takeIf { foreground == id })
            render()
        } else if (foreground == id && settings.overlay && settings.tracking && widget?.visible != true) {
            scheduleOverlayCheck()
        }
        if (!canMeasure(settings.tracking, settings.paused, foreground, window, id, event.windowId)) return

        val sample = ScrollSample(
            event.windowId, className, event.eventTime,
            if (Build.VERSION.SDK_INT >= 28) event.scrollDeltaX else null,
            if (Build.VERSION.SDK_INT >= 28) event.scrollDeltaY else null,
            event.scrollX, event.scrollY, event.maxScrollY,
            if (selected) event.currentItemIndex else event.fromIndex,
            if (selected) event.currentItemIndex else event.toIndex, event.itemCount,
            pager = pager,
            youtube = id == YOUTUBE,
            selected = selected,
            maxX = event.maxScrollX,
        )
        when (detector.route(sample, settling = settleJob?.isActive == true)) {
            ScrollRoute.Ignore -> return
            ScrollRoute.Pixels -> {
                recordMeasurement(id, sample, detector.acceptPixels(sample, display.frame.height()))
                return
            }
            ScrollRoute.Swipe -> if (!detector.observe(sample)) return
        }
        settleJob?.cancel()
        val completed = detector.takeCompletedShort(display.frame.height())
        if (completed != null) {
            settleJob = null
            recordMeasurement(id, sample, completed)
            return
        }
        settleJob = scope?.launch {
            delay(SETTLE_DELAY_MS)
            if (eligibleScreen() && canMeasure(settings.tracking, settings.paused,
                    foreground, window, id, sample.window)) {
                recordMeasurement(id, sample, detector.settle(display.frame.height()))
            }
        }
    }

    private fun scheduleOverlayCheck() {
        if (overlayCheck?.isActive == true) return
        overlayCheck = scope?.launch {
            // A system panel may still own the display on the first attempt.
            for (wait in listOf(400L, 1_000L, 2_000L)) {
                delay(wait)
                if (widget?.visible == true || foreground == null || !eligibleScreen()) return@launch
                failedOverlay = false
                render()
                if (!failedOverlay) break
            }
        }
    }

    private var lastLabel: Pair<String, String>? = null

    private fun overlayLabel(id: String): String {
        lastLabel?.takeIf { it.first == id }?.let { return it.second }
        val label = runCatching {
            packageManager.getApplicationInfo(id, 0).loadLabel(packageManager).toString()
        }.getOrDefault(appName(id))
        lastLabel = id to label
        return label
    }

    private fun resetSwipe() {
        settleJob?.cancel()
        settleJob = null
        detector.reset()
    }

    private fun recordMeasurement(id: String, sample: ScrollSample, measurement: Measurement?) {
        val viewport = display.frame.height()
        val um = measurement?.let { toMicrometres(it.pixels, viewport, display.ydpi, null) }
        val status = app.status.value
        if (measurement == null || um == null || um <= 0) {
            rejectedInContext++
            app.status.value = status.copy(
                limited = rejectedInContext >= 8 && !acceptedInContext ||
                    toMicrometres(viewport.toLong(), viewport, display.ydpi, null) == null)
            return
        }
        rejectedInContext = 0
        acceptedInContext = true
        val now = System.currentTimeMillis()
        val timestamp = now - (SystemClock.uptimeMillis() - sample.time).coerceIn(0, 30_000)
        app.refreshDay()
        app.stats.record(localDay(timestamp).toString(), id, um, measurement.page != null, timestamp)
        app.status.value = status.copy(limited = false)
    }

    private fun changeWindow(id: String?, windowId: Int, className: String?) {
        if (foreground != id || window != windowId || pane != className) {
            resetSwipe()
            rejectedInContext = 0
            acceptedInContext = false
            app.stats.flushSoon()
            failedOverlay = false
            if (id != null) app.status.value = app.status.value.copy(limited = false)
        }
        // Some feeds emit scroll events only from views excluded from the default stream.
        if (foreground != id || awaitFirstWindow || id == null) {
            val info = serviceInfo
            val flag = AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
            val flags = if (id != null || awaitFirstWindow)
                info.flags or flag else info.flags and flag.inv()
            if (flags != info.flags) {
                info.flags = flags
                serviceInfo = info
            }
        }
        foreground = id
        window = windowId
        pane = className
    }

    private fun eligibleScreen(): Boolean =
        getSystemService(PowerManager::class.java).isInteractive &&
            !getSystemService(KeyguardManager::class.java).isKeyguardLocked

    private fun render() {
        val settings = prefs
        val id = foreground?.takeIf { it in settings?.apps.orEmpty() && eligibleScreen() }
        val controller = widget ?: return
        if (id != null && settings != null && settings.accessibilityConsent == true && settings.tracking && settings.overlay && settings.onboarding && !failedOverlay) {
            failedOverlay = !controller.render(settings, display.frame, overlayLabel(id),
                rows.sumOf { it.total }, rows.filter { it.packageId == id }.sumOf { it.total })
            if (failedOverlay) scheduleOverlayCheck()
        } else controller.remove()
        app.status.value = app.status.value.copy(overlayError = failedOverlay)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (scope == null) return
        display = measureDisplay(this, wm)
        resetSwipe()
        failedOverlay = false
        render()
    }

    // Feedback interruption does not revoke the Android service connection.
    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        disconnect()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        disconnect()
        super.onDestroy()
    }

    private fun disconnect() {
        val owner = scope ?: return
        scope = null
        owner.cancel()
        overlayCheck = null
        unregisterReceiver(screen)
        widget?.remove()
        widget = null
        resetSwipe()
        foreground = null
        window = -1
        windowEventTime = 0L
        pane = null
        failedOverlay = false
        app.stats.flushSoon()
        app.status.value = TrackingStatus()
    }
}
