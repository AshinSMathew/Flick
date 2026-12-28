package `in`.ashinsabu.flick.data

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import `in`.ashinsabu.flick.countryCodeForName
import `in`.ashinsabu.flick.journey.Route
import `in`.ashinsabu.flick.journey.City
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
    val accessibilityConsent: Boolean? = null,
    val apps: Set<String> = emptySet(),
    val overlay: Boolean = true,
    val size: Float = 1f,
    val opacity: Float = 1f,
    val x: Float = 1f,
    val y: Float = 0.15f,
    val theme: ThemeChoice = ThemeChoice.Dark,
    val onboarding: Boolean = false,
    val paused: Boolean = false,
    val dailyLimitMetres: Int = 100,
    val appLimits: Map<LimitScope, Int> = emptyMap(),
    val username: String = "",
    val countryCode: String = "",
    val locationConflict: Boolean = false,
    val journeyRoute: String = "",
    val journeySeen: Long = 0L,
    val journeyAlerts: Boolean = true,
    val journeyLimit: Int = 2,
    val sentAlerts: Set<String> = emptySet(),
)

class Preferences(private val context: Context, private val scope: CoroutineScope) {
    private val defaults = Settings()
    private val consent = booleanPreferencesKey("accessibility_consent_v1")
    private val tracking = booleanPreferencesKey("tracking")
    private val apps = stringSetPreferencesKey("apps")
    private val overlay = booleanPreferencesKey("overlay")
    private val size = floatPreferencesKey("size")
    private val opacity = floatPreferencesKey("opacity")
    private val x = floatPreferencesKey("x")
    private val y = floatPreferencesKey("y")
    private val theme = stringPreferencesKey("theme")
    private val onboarding = booleanPreferencesKey("onboarding")
    private val limit = intPreferencesKey("daily_limit_metres")
    private val appLimitKeys = mapOf(
        LimitScope.Instagram to intPreferencesKey("instagram_limit_metres"),
        LimitScope.YouTube to intPreferencesKey("youtube_limit_metres"),
        LimitScope.Facebook to intPreferencesKey("facebook_limit_metres"),
        LimitScope.FacebookLite to intPreferencesKey("facebook_lite_limit_metres"),
    )
    private val countryCode = stringPreferencesKey("country_code")
    private val username = stringPreferencesKey("username")
    private fun limitKey(scope: LimitScope) = appLimitKeys[scope] ?: intPreferencesKey("limit_app_${scope.packageId}")
    private val receipts = stringSetPreferencesKey("sent_limit_alerts")
    private val alerts = booleanPreferencesKey("journey_alerts")
    private val daily = intPreferencesKey("journey_daily_max")
    fun journeyAlerts(on: Boolean) = edit { it[alerts] = on }
    fun journeyLimit(max: Int) = edit { it[daily] = max.coerceIn(1,3) }

    private val seen = androidx.datastore.preferences.core.longPreferencesKey("journey_displayed_um")
    private val route = stringPreferencesKey("journey_route_v1")
    private val paused = booleanPreferencesKey("paused")
    val state = MutableStateFlow<Settings?>(null)
    val error = MutableStateFlow(false)

    init {
        scope.launch {
            val previousCountry = context.getSharedPreferences("global_board", Context.MODE_PRIVATE)
                .getString("country", "").orEmpty()
            context.store.data.map { values ->
                Settings(
                    accessibilityConsent = values[consent],
                    tracking = values[tracking] ?: defaults.tracking,
                    apps = values[apps].orEmpty(),
                    overlay = values[overlay] ?: defaults.overlay,
                    size = values[size] ?: defaults.size,
                    opacity = values[opacity] ?: defaults.opacity,
                    x = values[x] ?: defaults.x,
                    y = values[y] ?: defaults.y,
                    theme = ThemeChoice.entries.find { it.name == values[theme] } ?: defaults.theme,
                    onboarding = values[onboarding] ?: defaults.onboarding,
                    journeyRoute = values[route].orEmpty(),
                    journeySeen = values[seen] ?: 0L,
                    journeyAlerts = values[alerts] ?: true,
                    journeyLimit = (values[daily] ?: 2).coerceIn(1,3),
                    paused = values[paused] ?: defaults.paused,
                    dailyLimitMetres = values[limit] ?: defaults.dailyLimitMetres,
                    appLimits = values[apps].orEmpty().mapNotNull { id ->
                        val scope = LimitScope(id)
                        values[limitKey(scope)]?.let { scope to it }
                    }.toMap(),
                    username = values[username].orEmpty(),
                    countryCode = run {
                        val saved = (values[countryCode] ?: previousCountry).uppercase()
                        val location = Route.origin(values[route].orEmpty())?.let { it.countryCode.ifEmpty { countryCodeForName(it.country) } }.orEmpty()
                        if (saved.isEmpty() || location.isEmpty() || saved == location) location.ifEmpty { saved } else saved
                    },
                    locationConflict = run {
                        val saved = (values[countryCode] ?: previousCountry).uppercase()
                        val location = Route.origin(values[route].orEmpty())?.let { it.countryCode.ifEmpty { countryCodeForName(it.country) } }.orEmpty()
                        saved.isNotEmpty() && location.isNotEmpty() && saved != location
                    },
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

    fun saveLimits(overall: Int, limits: Map<LimitScope, Int?>) = edit {
        it[limit] = overall.coerceIn(limitRange)
        for ((scope, metres) in limits) {
            val key = limitKey(scope)
            if (metres == null) it.remove(key) else it[key] = metres.coerceIn(limitRange)
        }
    }

    internal fun saveProfileAndLocation(name: String, city: City, routeValue: String) = edit {
        val code = city.countryCode.ifEmpty { countryCodeForName(city.country) }
        require(name.trim().matches(Regex("[A-Za-z0-9_.-]{2,24}")) && code.isNotEmpty())
        it[username] = name.trim()
        it[countryCode] = code
        if (it[route] != routeValue) it.remove(seen)
        it[route] = routeValue
    }

    fun saveProfile(name: String, code: String) = edit {
        it[username] = name.trim()
        it[countryCode] = code
    }

    fun markSent(sent: List<LimitAlert>) = edit {
        val day = sent.first().day
        val existing = it[receipts].orEmpty().filter { key -> key.startsWith("$day/") }
        it[receipts] = (existing + sent.map { alert -> alert.receipt }).toSet()
    }

    fun consentToTracking(accepted: Boolean) = edit {
        it[consent] = accepted
        it[tracking] = accepted
    }

    fun tracking(enabled: Boolean) = edit { it[tracking] = enabled }
    fun displayedJourney(expected: String, distance: Long) = edit {
        if (it[route] == expected && distance > (it[seen] ?: 0L)) it[seen] = distance
    }

    suspend fun saveJourney(encoded: String, expected: String? = null): Boolean {
        var changed = false
        try {
            context.store.edit {
                if (expected == null || it[route].orEmpty() == expected) {
                    if (!encoded.startsWith("#roads1\n") || !it[route].orEmpty().startsWith("#roads1\n")) it.remove(seen)
                    it[route] = encoded
                    // A background route extension or repair must not resolve a profile conflict.
                    if (!encoded.startsWith("#roads1\n")) Route.origin(encoded)?.let { city ->
                        city.countryCode.ifEmpty { countryCodeForName(city.country) }
                            .takeIf(String::isNotEmpty)?.let { code -> it[countryCode] = code }
                    }
                    changed = true
                }
            }
        } catch (_: IOException) { return false }
        return changed
    }

    suspend fun useJourneyLocationCountry(expected: String): Boolean {
        val city = Route.origin(expected) ?: return false
        val code = city.countryCode.ifEmpty { countryCodeForName(city.country) }
        if (code.isEmpty()) return false
        var changed = false
        try {
            context.store.edit {
                if (it[route].orEmpty() == expected) {
                    it[countryCode] = code
                    changed = true
                }
            }
        } catch (_: IOException) { return false }
        return changed
    }
    fun pause(value: Boolean) = edit { it[paused] = value }
    fun overlay(enabled: Boolean) = edit { it[overlay] = enabled }
    fun size(value: Float) = edit { it[size] = value }
    fun opacity(value: Float) = edit { it[opacity] = value }
    fun position(horizontal: Float, vertical: Float) = edit {
        it[x] = horizontal
        it[y] = vertical
    }

    fun theme(value: ThemeChoice) = edit { it[theme] = value.name }

    fun select(packages: Set<String>) = edit { it[apps] = packages }
    fun complete(packages: Set<String>) = edit {
        it[apps] = packages
        it[onboarding] = true
    }
}
