package com.anonymous.scrollmeter.data

import android.content.Context
import com.anonymous.scrollmeter.tracking.supportedPackages
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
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
    val theme: ThemeChoice = ThemeChoice.System,
    val onboarding: Boolean = false,
    val paused: Boolean = false,
)

class Preferences(private val context: Context, private val scope: CoroutineScope) {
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
    private val paused = booleanPreferencesKey("paused")
    val state = MutableStateFlow<Settings?>(null)
    val error = MutableStateFlow(false)

    init {
        scope.launch {
            context.store.data.map { values ->
                Settings(
                    values[tracking] ?: true, values[apps].orEmpty().intersect(supportedPackages), values[overlay] ?: true,
                    values[size] ?: 1f, values[opacity] ?: 1f, values[x] ?: 1f, values[y] ?: .15f,
                    values[calibration], ThemeChoice.entries.find { it.name == values[theme] }
                        ?: ThemeChoice.System, values[onboarding] ?: false, values[paused] ?: false,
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
    fun select(packages: Set<String>, enabled: Boolean) = edit {
        val selected = it[apps].orEmpty()
        it[apps] = if (enabled) selected + packages else selected - packages
    }
    fun complete(packages: Set<String>) = edit {
        it[apps] = packages
        it[onboarding] = true
    }
}
