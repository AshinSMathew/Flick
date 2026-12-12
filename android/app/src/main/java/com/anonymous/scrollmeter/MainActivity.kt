package com.anonymous.scrollmeter

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Intent
import android.database.ContentObserver
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.anonymous.scrollmeter.tracking.ScrollMeterAccessibilityService
import com.anonymous.scrollmeter.ui.ScrollMeter
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {
    private val enabled = MutableStateFlow(false)
    private val manager by lazy { getSystemService(AccessibilityManager::class.java) }
    private val listener = AccessibilityManager.AccessibilityStateChangeListener { refreshPermission() }
    private val permissionObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = refreshPermission()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        manager.addAccessibilityStateChangeListener(listener)
        contentResolver.registerContentObserver(
            Settings.Secure.getUriFor(Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES),
            false, permissionObserver,
        )
        setContent {
            ScrollMeter(application as ScrollMeterApp, enabled) {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }
    }

    override fun onStart() {
        super.onStart()
        (application as ScrollMeterApp).updates.opened()
    }

    override fun onResume() {
        super.onResume()
        refreshPermission()
        (application as ScrollMeterApp).apply {
            refreshDay()
            limitNotifier.refreshPermission()
        }
    }

    private fun refreshPermission() {
        val service = ComponentName(this, ScrollMeterAccessibilityService::class.java)
        enabled.value = manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            .any { ComponentName(it.resolveInfo.serviceInfo.packageName, it.resolveInfo.serviceInfo.name) == service }
    }

    override fun onDestroy() {
        manager.removeAccessibilityStateChangeListener(listener)
        contentResolver.unregisterContentObserver(permissionObserver)
        super.onDestroy()
    }
}
