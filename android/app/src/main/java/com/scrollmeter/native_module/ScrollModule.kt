package com.scrollmeter.native_module

import android.content.Intent
import android.provider.Settings
import com.facebook.react.bridge.*
import com.scrollmeter.database.ScrollRepository
import com.scrollmeter.service.ScrollAccessibilityService
import com.scrollmeter.service.ScrollForegroundService
import kotlinx.coroutines.*

class ScrollModule(reactContext: ReactApplicationContext) :
    ReactContextBaseJavaModule(reactContext) {

    override fun getName(): String = "ScrollModule"

    private val repository = ScrollRepository(reactContext.applicationContext)
    private val moduleScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    // ── Tracking Control ─────────────────────────────────────────────────────

    @ReactMethod
    fun startTracking(promise: Promise) {
        try {
            val intent = Intent(reactApplicationContext, ScrollForegroundService::class.java).apply {
                action = ScrollForegroundService.ACTION_START
            }
            reactApplicationContext.startForegroundService(intent)
            promise.resolve(true)
        } catch (e: Exception) {
            promise.reject("START_ERROR", e.message)
        }
    }

    @ReactMethod
    fun stopTracking(promise: Promise) {
        try {
            val intent = Intent(reactApplicationContext, ScrollForegroundService::class.java).apply {
                action = ScrollForegroundService.ACTION_STOP
            }
            reactApplicationContext.startService(intent)
            promise.resolve(true)
        } catch (e: Exception) {
            promise.reject("STOP_ERROR", e.message)
        }
    }

    // ── Stats Retrieval ───────────────────────────────────────────────────────

    @ReactMethod
    fun getTodayStats(promise: Promise) {
        moduleScope.launch {
            try {
                val stats = repository.getTodayStats()
                val map = Arguments.createMap().apply {
                    putDouble("distanceMeters", stats.distanceMeters)
                    putInt("scrollCount", stats.scrollCount)
                    putDouble("sessionDuration", stats.sessionDuration.toDouble())
                    putInt("videosViewed", stats.videosViewed)
                    putDouble("instagramDistance", stats.instagramDistance)
                    putDouble("youtubeDistance", stats.youtubeDistance)
                    putDouble("tiktokDistance", stats.tiktokDistance)
                    putInt("instagramScrolls", stats.instagramScrolls)
                    putInt("youtubeScrolls", stats.youtubeScrolls)
                    putInt("tiktokScrolls", stats.tiktokScrolls)
                }
                promise.resolve(map)
            } catch (e: Exception) {
                promise.reject("STATS_ERROR", e.message)
            }
        }
    }

    @ReactMethod
    fun getLifetimeStats(promise: Promise) {
        moduleScope.launch {
            try {
                val totalDistance = repository.getTotalDistanceMeters()
                val totalScrolls = repository.getTotalScrolls()
                val totalDuration = repository.getTotalDuration()
                val totalVideos = repository.getTotalVideos()

                val map = Arguments.createMap().apply {
                    putDouble("distanceMeters", totalDistance)
                    putDouble("scrollCount", totalScrolls.toDouble())
                    putDouble("sessionDuration", totalDuration.toDouble())
                    putDouble("videosViewed", totalVideos.toDouble())
                }
                promise.resolve(map)
            } catch (e: Exception) {
                promise.reject("LIFETIME_ERROR", e.message)
            }
        }
    }

    @ReactMethod
    fun getWeeklyStats(promise: Promise) {
        moduleScope.launch {
            try {
                val days = repository.getLast7Days()
                val array = Arguments.createArray()
                days.forEach { day ->
                    val map = Arguments.createMap().apply {
                        putString("date", day.date)
                        putDouble("distanceMeters", day.distanceMeters)
                        putInt("scrollCount", day.scrollCount)
                        putDouble("instagramDistance", day.instagramDistance)
                        putDouble("youtubeDistance", day.youtubeDistance)
                        putDouble("tiktokDistance", day.tiktokDistance)
                    }
                    array.pushMap(map)
                }
                promise.resolve(array)
            } catch (e: Exception) {
                promise.reject("WEEKLY_ERROR", e.message)
            }
        }
    }

    @ReactMethod
    fun getMonthlyStats(promise: Promise) {
        moduleScope.launch {
            try {
                val days = repository.getLast30Days()
                val array = Arguments.createArray()
                days.forEach { day ->
                    val map = Arguments.createMap().apply {
                        putString("date", day.date)
                        putDouble("distanceMeters", day.distanceMeters)
                        putInt("scrollCount", day.scrollCount)
                        putDouble("instagramDistance", day.instagramDistance)
                        putDouble("youtubeDistance", day.youtubeDistance)
                        putDouble("tiktokDistance", day.tiktokDistance)
                    }
                    array.pushMap(map)
                }
                promise.resolve(array)
            } catch (e: Exception) {
                promise.reject("MONTHLY_ERROR", e.message)
            }
        }
    }

    @ReactMethod
    fun getCurrentDistance(promise: Promise) {
        promise.resolve(ScrollAccessibilityService.todayDistance)
    }

    @ReactMethod
    fun getCurrentApp(promise: Promise) {
        promise.resolve(ScrollAccessibilityService.currentApp)
    }

    @ReactMethod
    fun isServiceRunning(promise: Promise) {
        promise.resolve(ScrollAccessibilityService.isRunning)
    }

    @ReactMethod
    fun isAccessibilityEnabled(promise: Promise) {
        try {
            val services = Settings.Secure.getString(
                reactApplicationContext.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: ""
            val enabled = services.contains("com.scrollmeter/.service.ScrollAccessibilityService")
            promise.resolve(enabled)
        } catch (e: Exception) {
            promise.resolve(false)
        }
    }

    @ReactMethod
    fun openAccessibilitySettings(promise: Promise) {
        try {
            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            reactApplicationContext.startActivity(intent)
            promise.resolve(true)
        } catch (e: Exception) {
            promise.reject("SETTINGS_ERROR", e.message)
        }
    }

    @ReactMethod
    fun resetStatistics(promise: Promise) {
        moduleScope.launch {
            try {
                repository.resetAll()
                promise.resolve(true)
            } catch (e: Exception) {
                promise.reject("RESET_ERROR", e.message)
            }
        }
    }
}
