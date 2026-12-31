package `in`.ashinsabu.flick

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Intent
import android.database.ContentObserver
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import `in`.ashinsabu.flick.tracking.ScrollMeterAccessibilityService
import `in`.ashinsabu.flick.ui.Flick
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {
    private var globalWeek by androidx.compose.runtime.mutableStateOf<String?>(null)

    private var destination by androidx.compose.runtime.mutableStateOf<Intent?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        destination = intent
        (application as FlickApp).journeyFocus.value = intent.getStringExtra(JOURNEY_FOCUS)
        globalWeek = resultWeek(intent.getStringExtra(RESULT_WEEK))?.toString()
    }

    private val enabled = MutableStateFlow(false)
    private val manager by lazy { getSystemService(AccessibilityManager::class.java) }
    private val listener = AccessibilityManager.AccessibilityStateChangeListener { refreshPermission() }
    private val permissionObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = refreshPermission()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) globalWeek = resultWeek(intent.getStringExtra(RESULT_WEEK))?.toString()
        if (savedInstanceState == null) (application as FlickApp).journeyFocus.value = intent.getStringExtra(JOURNEY_FOCUS)
        if (savedInstanceState == null) destination = intent
        enableEdgeToEdge()
        manager.addAccessibilityStateChangeListener(listener)
        contentResolver.registerContentObserver(
            Settings.Secure.getUriFor(Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES),
            false, permissionObserver,
        )
        setContent {
            Flick(application as FlickApp, enabled, globalWeek, { globalWeek = null }, destination, { destination = null }) {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshPermission()
        (application as FlickApp).apply {
            recoverUploads()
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
