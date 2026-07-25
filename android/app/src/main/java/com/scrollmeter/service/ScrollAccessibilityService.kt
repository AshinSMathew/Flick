package com.scrollmeter.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Intent
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import com.scrollmeter.database.ScrollRepository
import com.scrollmeter.utils.DistanceCalculator
import kotlinx.coroutines.*

class ScrollAccessibilityService : AccessibilityService() {

    companion object {
        private const val TAG = "ScrollAccessibility"

        const val ACTION_SCROLL_UPDATE = "com.scrollmeter.SCROLL_UPDATE"
        const val EXTRA_DISTANCE_TODAY = "distance_today"
        const val EXTRA_SCROLL_COUNT = "scroll_count"
        const val EXTRA_CURRENT_APP = "current_app"

        val SUPPORTED_APPS = setOf(
            "com.instagram.android",
            "com.google.android.youtube",
            "com.zhiliaoapp.musically"
        )

        @Volatile var isRunning = false
        @Volatile var todayDistance = 0.0
        @Volatile var todayScrolls = 0
        @Volatile var currentApp = ""
    }

    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private lateinit var repository: ScrollRepository

    // Per-app tracking for current session
    private var currentSessionId: Long = -1L
    private var sessionDistance = 0.0
    private var sessionScrolls = 0
    private var sessionApp = ""
    private var sessionStartTime = 0L
    private var lastDurationTimestamp = 0L

    // Used to calculate real scroll delta per event
    private var lastScrollY = -1
    private var lastScrollX = -1

    override fun onServiceConnected() {
        super.onServiceConnected()
        repository = ScrollRepository(applicationContext)

        // Reload today's running totals
        serviceScope.launch {
            val stats = repository.getTodayStats()
            todayDistance = stats.distanceMeters
            todayScrolls = stats.scrollCount
        }

        val info = serviceInfo ?: AccessibilityServiceInfo()
        info.eventTypes = (
            AccessibilityEvent.TYPE_VIEW_SCROLLED or
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        )
        info.feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
        info.notificationTimeout = 100
        info.packageNames = SUPPORTED_APPS.toTypedArray()
        serviceInfo = info

        isRunning = true
        Log.d(TAG, "AccessibilityService connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        val pkg = event.packageName?.toString() ?: return
        if (pkg !in SUPPORTED_APPS) return

        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                handleAppSwitch(pkg)
            }
            AccessibilityEvent.TYPE_VIEW_SCROLLED -> {
                handleScrollEvent(event, pkg)
            }
        }
    }

    private fun handleAppSwitch(pkg: String) {
        if (pkg == currentApp) return

        // End previous session and flush duration
        if (currentSessionId != -1L && sessionApp in SUPPORTED_APPS) {
            val capturedId = currentSessionId
            val capturedDistance = sessionDistance
            val capturedScrolls = sessionScrolls
            val now = System.currentTimeMillis()
            val durationDelta = if (lastDurationTimestamp > 0) now - lastDurationTimestamp else 0L
            serviceScope.launch {
                if (durationDelta > 0L) {
                    repository.addSessionDuration(durationDelta)
                }
                repository.endSession(capturedId, capturedDistance, capturedScrolls)
            }
        }

        currentApp = pkg
        sessionDistance = 0.0
        sessionScrolls = 0
        sessionApp = pkg
        lastScrollY = -1
        lastScrollX = -1
        sessionStartTime = System.currentTimeMillis()
        lastDurationTimestamp = sessionStartTime

        // Start new session and count a new video visit
        serviceScope.launch {
            val id = repository.startSession(pkg)
            currentSessionId = id
            repository.addVideoView(pkg)
        }
        Log.d(TAG, "Switched to app: $pkg")
    }

    private fun handleScrollEvent(event: AccessibilityEvent, pkg: String) {
        val now = System.currentTimeMillis()
        val durationDelta = if (lastDurationTimestamp > 0) now - lastDurationTimestamp else 0L
        lastDurationTimestamp = now

        // Detect if this is a vertical scroll by comparing scroll position
        val scrollY = event.scrollY
        val scrollX = event.scrollX

        val deltaY = if (lastScrollY >= 0) Math.abs(scrollY - lastScrollY) else 0
        val deltaX = if (lastScrollX >= 0) Math.abs(scrollX - lastScrollX) else 0

        // Only count predominantly vertical scrolls
        if (deltaY > 0 && deltaY > deltaX) {
            val distanceMeters = if (deltaY > 10) {
                DistanceCalculator.scrollDeltaToMeters(applicationContext, deltaY)
            } else {
                DistanceCalculator.metersPerSwipe(applicationContext)
            }

            sessionDistance += distanceMeters
            sessionScrolls++
            todayDistance += distanceMeters
            todayScrolls++

            serviceScope.launch {
                repository.addScrollEvent(distanceMeters, pkg, durationDelta)
            }

            broadcastUpdate()
        } else if (lastScrollY == -1) {
            // First event — just record baseline and session duration
            val distanceMeters = DistanceCalculator.metersPerSwipe(applicationContext)
            sessionDistance += distanceMeters
            sessionScrolls++
            todayDistance += distanceMeters
            todayScrolls++
            serviceScope.launch {
                repository.addScrollEvent(distanceMeters, pkg, durationDelta)
            }
            broadcastUpdate()
        } else if (durationDelta > 0L) {
            // No scroll delta recognized but still count active session time
            serviceScope.launch {
                repository.addSessionDuration(durationDelta)
            }
        }

        lastScrollY = scrollY
        lastScrollX = scrollX
    }

    private fun broadcastUpdate() {
        val intent = Intent(ACTION_SCROLL_UPDATE).apply {
            putExtra(EXTRA_DISTANCE_TODAY, todayDistance)
            putExtra(EXTRA_SCROLL_COUNT, todayScrolls)
            putExtra(EXTRA_CURRENT_APP, currentApp)
            setPackage(packageName)
        }
        sendBroadcast(intent)
    }

    override fun onInterrupt() {
        Log.d(TAG, "AccessibilityService interrupted")
    }

    override fun onDestroy() {
        isRunning = false
        if (currentSessionId != -1L && sessionApp.isNotEmpty()) {
            val now = System.currentTimeMillis()
            val durationDelta = if (lastDurationTimestamp > 0) now - lastDurationTimestamp else 0L
            runBlocking {
                if (durationDelta > 0L) {
                    repository.addSessionDuration(durationDelta)
                }
                repository.endSession(currentSessionId, sessionDistance, sessionScrolls)
            }
        }
        serviceScope.cancel()
        super.onDestroy()
    }
}
