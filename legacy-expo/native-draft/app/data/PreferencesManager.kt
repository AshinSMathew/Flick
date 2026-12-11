package com.scrollmeter.app.data

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.map

private val Context.store by preferencesDataStore("settings")

data class WidgetPosition(val x: Float, val y: Float)
enum class ThemeChoice { SYSTEM, DARK, LIGHT }

data class Settings(
    val tracking: Boolean = true,
    val apps: Set<String> = emptySet(),
    val widget: Boolean = true,
    val position: WidgetPosition? = null,
    val size: Float = 1f,
    val opacity: Float = 0.96f,
    val theme: ThemeChoice = ThemeChoice.SYSTEM,
    val calibration: Double? = null,
    val onboarded: Boolean = false
)

class PreferencesManager(context: Context) {
    private val store = context.store
    private val tracking = booleanPreferencesKey("tracking")
    private val apps = stringSetPreferencesKey("apps")
    private val widget = booleanPreferencesKey("widget")
    private val x = floatPreferencesKey("widget_x")
    private val y = floatPreferencesKey("widget_y")
    private val size = floatPreferencesKey("widget_size")
    private val opacity = floatPreferencesKey("widget_opacity")
    private val theme = stringPreferencesKey("theme")
    private val calibration = doublePreferencesKey("calibration_cm")
    private val onboarded = booleanPreferencesKey("onboarded")

    val settings = store.data.map { p ->
        Settings(
            p[tracking] ?: true, p[apps].orEmpty(), p[widget] ?: true,
            p[x]?.let { px -> p[y]?.let { py -> WidgetPosition(px, py) } },
            (p[size] ?: 1f).coerceIn(0.85f, 1.3f),
            (p[opacity] ?: 0.96f).coerceIn(0.5f, 1f),
            ThemeChoice.entries.firstOrNull { it.name == p[theme] } ?: ThemeChoice.SYSTEM,
            p[calibration]?.takeIf { it.isFinite() && it in 3.0..100.0 },
            p[onboarded] ?: false
        )
    }

    suspend fun tracking(value: Boolean) { store.edit { it[tracking] = value } }
    suspend fun widget(value: Boolean) { store.edit { it[widget] = value } }
    suspend fun size(value: Float) { store.edit { it[size] = value } }
    suspend fun opacity(value: Float) { store.edit { it[opacity] = value } }
    suspend fun theme(value: ThemeChoice) { store.edit { it[theme] = value.name } }
    suspend fun app(packageId: String, enabled: Boolean) {
        store.edit { it[apps] = if (enabled) it[apps].orEmpty() + packageId else it[apps].orEmpty() - packageId }
    }
    suspend fun position(value: WidgetPosition?) {
        store.edit {
            if (value == null) {
                it.remove(x)
                it.remove(y)
            } else {
                it[x] = value.x
                it[y] = value.y
            }
        }
    }
    suspend fun calibration(value: Double?) {
        require(value == null || value.isFinite() && value in 3.0..100.0)
        store.edit { if (value == null) it.remove(calibration) else it[calibration] = value }
    }
    suspend fun finishOnboarding() { store.edit { it[onboarded] = true } }
}
