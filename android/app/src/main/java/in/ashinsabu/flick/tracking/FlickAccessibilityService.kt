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
import kotlinx.coroutines.yield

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
    private var current = CounterWindow()
    private val foreground get() = current.selected(prefs)
    private val window get() = current.window
    private val pane get() = current.pane
    private var rejectedInContext = 0
    private var acceptedInContext = false
    private var windowEventTime = 0L
    private var rows = emptyList<`in`.ashinsabu.flick.data.DailyScrollStats>()
    private var failedOverlay = false

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_OFF) {
                changeWindow(CounterWindow())
                windowEventTime = SystemClock.uptimeMillis()
            }
            app.refreshDay()
            render()
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        if (scope != null) return
        display = measureDisplay(this, wm)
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
                changeWindow(CounterWindow(packageName))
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
        val owner = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        scope = owner
        owner.launch { app.preferences.state.collect(::updatePreferences) }
        owner.launch {
            app.stats.todayRows.collect {
                rows = it
                render()
            }
        }
    }

    private fun updatePreferences(settings: Settings?) {
        val previous = prefs
        prefs = settings
        if (previous?.tracking != settings?.tracking ||
            previous?.accessibilityConsent != settings?.accessibilityConsent) {
            current = CounterWindow()
        }
        if (previous?.accessibilityConsent != settings?.accessibilityConsent || previous?.tracking != settings?.tracking || previous?.paused != settings?.paused ||
            previous?.apps != settings?.apps || previous?.onboarding != settings?.onboarding
        ) {
            updateEventFilter()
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
            if (current.confirmed != null || current.suppressed) {
                changeWindow(CounterWindow())
                render()
            }
            return
        }
        val id = event.packageName?.toString().orEmpty()
        val className = event.className?.toString().orEmpty()
        if (id == packageName && className != MainActivity::class.java.name) return
        val transition = event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        val focused = event.eventType == AccessibilityEvent.TYPE_VIEW_FOCUSED
        if (transition || focused || event.isPassword || restrictedWindow(id, className)) {
            val keyboard = if (transition) ComponentName.unflattenFromString(
                Secure.getString(contentResolver, Secure.DEFAULT_INPUT_METHOD).orEmpty()
            )?.packageName else null
            val kind = classifyWindow(id, className, keyboard, event.isPassword)
            val next = when {
                kind == WindowKind.Restricted -> current.enter(id, event.windowId, className, kind)
                transition && Build.VERSION.SDK_INT >= 28 &&
                    event.contentChangeTypes and AccessibilityEvent.CONTENT_CHANGE_TYPE_PANE_DISAPPEARED != 0 ->
                    current.dismiss(id, event.windowId)
                transition -> current.enter(id, event.windowId, className, kind)
                focused && kind == WindowKind.App && id in prefs?.apps.orEmpty() &&
                    current.acceptsReturn(id, event.windowId, focused = true) ->
                    CounterWindow(id, event.windowId, pane)
                else -> return
            }
            windowEventTime = event.eventTime
            if (next == current && current.suppressed) return
            changeWindow(next)
            render()
            return
        }
        if (id !in prefs?.apps.orEmpty() || sensitiveWindow(id) ||
            !current.acceptsReturn(id, event.windowId, focused = false)) return
        val pager = isPager(id, className, event.maxScrollX, event.maxScrollY, pane)
        val selected = event.eventType == AccessibilityEvent.TYPE_VIEW_SELECTED
        if (selected) {
            if (!pager || event.currentItemIndex < 0) return
        } else if (event.eventType != AccessibilityEvent.TYPE_VIEW_SCROLLED) return
        val settings = prefs ?: return
        if (id !in settings.apps || !settings.onboarding) return
        // Some OEMs send only the next feed event after the panel closes.
        if (foreground != id || window != event.windowId || current.kind != WindowKind.App) {
            windowEventTime = event.eventTime
            changeWindow(CounterWindow(id, event.windowId, pane))
            render()
        } else if (settings.overlay && widget?.visible != true) {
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
            if (!current.suppressed && eligibleScreen() && canMeasure(settings.tracking, settings.paused,
                    foreground, window, id, sample.window)) {
                recordMeasurement(id, sample, detector.settle(display.frame.height()))
            }
        }
    }

    private fun scheduleOverlayCheck() {
        if (overlayCheck?.isActive == true) return
        overlayCheck = scope?.launch {
            // Leave WindowManager's detach callback first. Back off only after actual failures.
            yield()
            for (wait in listOf(0L, 400L, 1_000L, 2_000L)) {
                if (wait > 0) delay(wait)
                if (widget?.visible == true || visibleApp() == null) return@launch
                failedOverlay = false
                render()
                if (!failedOverlay) return@launch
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

    private fun changeWindow(next: CounterWindow) {
        if (next == current) return
        val changedApp = current.confirmed != next.confirmed || window != next.window || pane != next.pane
        if (changedApp || next.suppressed) resetSwipe()
        if (changedApp) {
            rejectedInContext = 0
            acceptedInContext = false
            app.stats.flushSoon()
            if (next.selected(prefs) != null) app.status.value = app.status.value.copy(limited = false)
        }
        current = next
        failedOverlay = false
        updateEventFilter()
    }

    private fun updateEventFilter() {
        // No window-content access. Listen for focus only during startup or suppression,
        // when the underlying app may regain focus without a window-state event.
        val info = serviceInfo ?: return
        val include = AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS
        val focus = AccessibilityEvent.TYPE_VIEW_FOCUSED
        val flags = if (foreground != null || current.confirmed == null) info.flags or include
            else info.flags and include.inv()
        val settings = prefs
        val awaiting = settings?.tracking == true && settings.accessibilityConsent == true &&
            settings.onboarding && (current.confirmed == null || current.suppressed)
        val events = if (awaiting) info.eventTypes or focus else info.eventTypes and focus.inv()
        if (flags != info.flags || events != info.eventTypes) {
            info.flags = flags
            info.eventTypes = events
            serviceInfo = info
        }
    }

    private fun eligibleScreen(): Boolean =
        getSystemService(PowerManager::class.java).isInteractive &&
            !getSystemService(KeyguardManager::class.java).isKeyguardLocked

    private fun visibleApp() = current.visibleApp(prefs, scope != null, eligibleScreen())

    private fun render() {
        val settings = prefs
        val controller = widget ?: return
        val id = visibleApp()
        if (id != null && settings != null) {
            if (failedOverlay && overlayCheck?.isActive == true) return
            failedOverlay = !controller.render(settings, display.frame, overlayLabel(id),
                rows.sumOf { it.total }, rows.filter { it.packageId == id }.sumOf { it.total })
            if (failedOverlay) scheduleOverlayCheck()
        } else {
            overlayCheck?.cancel()
            overlayCheck = null
            failedOverlay = false
            controller.remove()
        }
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
        current = CounterWindow()
        prefs = null
        windowEventTime = 0L
        failedOverlay = false
        app.stats.flushSoon()
        app.status.value = TrackingStatus()
    }
}
