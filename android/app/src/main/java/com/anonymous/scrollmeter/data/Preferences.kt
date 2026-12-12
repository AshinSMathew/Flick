package com.anonymous.scrollmeter.data

import android.content.Context
import com.anonymous.scrollmeter.tracking.supportedPackages
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.launch
import java.io.IOException

private val Context.store by preferencesDataStore("scroll_meter")

enum class ThemeChoice { System, Light, Dark }

data class Settings(
    val tracking: Boolean = true,
    val apps: Set<String> = emptySet(),
    val overlay: Boolean = true,
    val size: Float = 1f,
    val opacity: Float = 1f,
    val x: Float = 1f,
    val y: Float = 0.15f,
    val calibration: Double? = null,
    val theme: ThemeChoice = ThemeChoice.Dark,
    val onboarding: Boolean = false,
    val paused: Boolean = false,
    val dailyLimitMetres: Int = 100,
    val appLimits: Map<LimitScope, Int> = emptyMap(),
    val limitAlerts: Boolean = false,
    val sentAlerts: Set<String> = emptySet(),
)

class Preferences(private val context: Context, private val scope: CoroutineScope) {
    private val defaults = Settings()
    private val tracking = booleanPreferencesKey("tracking")
    private val apps = stringSetPreferencesKey("apps")
    private val overlay = booleanPreferencesKey("overlay")
    private val size = floatPreferencesKey("size")
    private val opacity = floatPreferencesKey("opacity")
    private val x = floatPreferencesKey("x")
    private val y = floatPreferencesKey("y")
    private val calibration = doublePreferencesKey("calibration")
    private val theme = stringPreferencesKey("theme")
    private val onboarding = booleanPreferencesKey("onboarding")
    private val limit = intPreferencesKey("daily_limit_metres")
    private val appLimitKeys = mapOf(
        LimitScope.Instagram to intPreferencesKey("instagram_limit_metres"),
        LimitScope.YouTube to intPreferencesKey("youtube_limit_metres"),
        LimitScope.Facebook to intPreferencesKey("facebook_limit_metres"),
        LimitScope.FacebookLite to intPreferencesKey("facebook_lite_limit_metres"),
    )
    private val alerts = booleanPreferencesKey("limit_alerts")
    private val receipts = stringSetPreferencesKey("sent_limit_alerts")
    private val paused = booleanPreferencesKey("paused")
    val state = MutableStateFlow<Settings?>(null)
    val error = MutableStateFlow(false)

    init {
        scope.launch {
            context.store.data.map { values ->
                Settings(
                    tracking = values[tracking] ?: defaults.tracking,
                    apps = values[apps].orEmpty().intersect(supportedPackages),
                    overlay = values[overlay] ?: defaults.overlay,
                    size = values[size] ?: defaults.size,
                    opacity = values[opacity] ?: defaults.opacity,
                    x = values[x] ?: defaults.x,
                    y = values[y] ?: defaults.y,
                    calibration = values[calibration],
                    theme = ThemeChoice.entries.find { it.name == values[theme] } ?: defaults.theme,
                    onboarding = values[onboarding] ?: defaults.onboarding,
                    paused = values[paused] ?: defaults.paused,
                    dailyLimitMetres = values[limit] ?: defaults.dailyLimitMetres,
                    appLimits = appLimitKeys.mapNotNull { (scope, key) ->
                        values[key]?.let { scope to it }
                    }.toMap(),
                    limitAlerts = values[alerts] ?: false,
                    sentAlerts = values[receipts].orEmpty(),
                )
            }.retryWhen { failure, _ ->
                if (failure !is IOException) return@retryWhen false
                error.value = true
                state.value = null
                delay(3_000)
                true
            }.collect {
                state.value = it
                error.value = false
            }
        }
    }

    private fun edit(change: (MutablePreferences) -> Unit) = scope.launch {
        try {
            context.store.edit { change(it) }
            error.value = false
        } catch (_: IOException) {
            error.value = true
        }
    }

    fun saveLimits(overall: Int, limits: Map<LimitScope, Int?>, notify: Boolean) = edit {
        it[limit] = overall.coerceIn(limitRange)
        for ((scope, metres) in limits) {
            val key = appLimitKeys[scope] ?: continue
            if (metres == null) it.remove(key) else it[key] = metres.coerceIn(limitRange)
        }
        it[alerts] = notify
    }

    fun markSent(sent: List<LimitAlert>) = edit {
        val day = sent.first().day
        val existing = it[receipts].orEmpty().filter { key -> key.startsWith("$day/") }
        it[receipts] = (existing + sent.map { alert -> alert.receipt }).toSet()
    }

    fun clearAlerts() = edit { it.remove(receipts) }
    fun tracking(enabled: Boolean) = edit { it[tracking] = enabled }
    fun pause(value: Boolean) = edit { it[paused] = value }
    fun overlay(enabled: Boolean) = edit { it[overlay] = enabled }
    fun size(value: Float) = edit { it[size] = value }
    fun opacity(value: Float) = edit { it[opacity] = value }
    fun position(horizontal: Float, vertical: Float) = edit {
        it[x] = horizontal
        it[y] = vertical
    }
    fun calibration(cm: Double?) = edit {
        if (cm == null) it.remove(calibration) else it[calibration] = cm
    }
    fun theme(value: ThemeChoice) = edit { it[theme] = value.name }
    fun select(packageId: String, enabled: Boolean) = edit {
        val selected = it[apps].orEmpty()
        it[apps] = if (enabled) selected + packageId else selected - packageId
    }
    fun complete(packages: Set<String>) = edit {
        it[apps] = packages
        it[onboarding] = true
    }
}
