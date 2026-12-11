package com.anonymous.scrollmeter

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent

class ScrollAccessibilityService : AccessibilityService() {

    private var currentMeters = 0.0
    private var isOverlayShowing = false
    private var currentAppName = "REELS"

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return

        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                val packageName = event.packageName?.toString() ?: ""
                handlePackageChange(packageName)
            }
            AccessibilityEvent.TYPE_VIEW_SCROLLED -> {
                if (isOverlayShowing) {
                    currentMeters += 0.14
                    updateOverlay()
                }
            }
        }
    }

    private fun handlePackageChange(packageName: String) {
        val isTargetApp = when {
            packageName.contains("instagram") -> {
                currentAppName = "INSTAGRAM"
                true
            }
            packageName.contains("youtube") -> {
                currentAppName = "SHORTS"
                true
            }
            packageName.contains("tiktok") || packageName.contains("musically") -> {
                currentAppName = "TIKTOK"
                true
            }
            else -> false
        }

        if (isTargetApp && !isOverlayShowing) {
            showOverlayService()
        } else if (!isTargetApp && isOverlayShowing) {
            hideOverlayService()
        }
    }

    private fun showOverlayService() {
        isOverlayShowing = true
        val intent = Intent(this, OverlayService::class.java).apply {
            putExtra("meters", currentMeters)
            putExtra("app", currentAppName)
        }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
    }

    private fun updateOverlay() {
        val intent = Intent(this, OverlayService::class.java).apply {
            putExtra("meters", currentMeters)
            putExtra("app", currentAppName)
        }
        startService(intent)
    }

    private fun hideOverlayService() {
        isOverlayShowing = false
        val intent = Intent(this, OverlayService::class.java)
        stopService(intent)
    }

    override fun onInterrupt() {}
}
