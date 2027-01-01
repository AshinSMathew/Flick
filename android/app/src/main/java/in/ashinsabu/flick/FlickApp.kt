package `in`.ashinsabu.flick

import android.app.Application
import `in`.ashinsabu.flick.journey.PlaceIndex
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.util.Log
import androidx.room.Room
import `in`.ashinsabu.flick.data.Preferences
import `in`.ashinsabu.flick.data.FlickDatabase
import `in`.ashinsabu.flick.data.ScrollStatsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.LocalDate
import java.time.ZonedDateTime

data class TrackingStatus(
    val connected: Boolean = false,
    val limited: Boolean = false,
    val overlayError: Boolean = false,
)

class FlickApp : Application() {
    internal val announcements by lazy { AnnouncementRegistration(this) }
    internal val notices by lazy { NotificationCoordinator(this) }
    internal val roadJournal = MutableStateFlow<`in`.ashinsabu.flick.journey.Journal?>(null)
    internal val roadRetry = MutableStateFlow(0L)
    internal val roadRetryPending = MutableStateFlow(false)
    internal val journeyFocus = MutableStateFlow<String?>(null)
    internal val places by lazy { PlaceIndex() }
    internal val global by lazy { GlobalBoard(this) }
    internal val circle by lazy { FriendCircle(this) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    internal val limitNotifier by lazy { LimitNotifier(this) }
    val preferences by lazy { Preferences(this, scope) }
    val stats by lazy {
        val db = Room.databaseBuilder(this, FlickDatabase::class.java, "scroll_stats.db")
            .addMigrations(FlickDatabase.migration1To2, FlickDatabase.migration2To3, FlickDatabase.migration3To4).build()
        ScrollStatsRepository(db, scope).apply { selectDay(today.value.toString()) }
    }
    private val safety by lazy { getSharedPreferences("community", MODE_PRIVATE) }
    internal val blocked by lazy { MutableStateFlow(safety.getStringSet("blocked", null).orEmpty().toSet()) }
    internal fun setBlocked(key: String, hide: Boolean) {
        val next = if (hide) blocked.value + key else blocked.value - key
        safety.edit().putStringSet("blocked", next).apply()
        blocked.value = next
    }

    val status = MutableStateFlow(TrackingStatus())
    val today = MutableStateFlow(LocalDate.now())
    private var midnight: Job? = null

    override fun onCreate() {
        super.onCreate()
        createAnnouncementsChannel()
        announcements.refresh()
        scheduleUploads()
        scope.launch(Dispatchers.IO) {
            // Remove only the obsolete extracted indexes on upgrade.
            for (version in 3..4) java.io.File(cacheDir, "journey-places-v$version.db").delete()
        }
        try {
            getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(
                UploadConnectivity {
                    if (roadRetryPending.value) roadRetry.value++
                    if (circle.configured) scope.launch { recoverUploads() }
                }
            )
        } catch (e: RuntimeException) {
            Log.w("Flick", "Network callback unavailable, using scheduled retries")
        }
        scheduleNotices()
        scope.launch { watchTracking() }
        scope.launch { limitNotifier.monitor() }
        scope.launch { monitorJourney() }
        scope.launch {
            val local = preferences.state.mapNotNull { settings ->
                settings?.let { GlobalProfile(it.username, it.countryCode) }
            }.distinctUntilChanged()
            combine(local, global.profile) { saved, member -> saved.takeIf { member != null && it != member && it.country.isNotEmpty() } }
                .collect { changed -> if (changed != null) global.queueProfileUpdate() }
        }
        listen(this, object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                refreshDay()
                if (intent.action == Intent.ACTION_TIME_CHANGED || intent.action == Intent.ACTION_TIMEZONE_CHANGED) {
                    scheduleUploads(reset = true)
                    scheduleNotices()
                }
                scheduleMidnight()
            }
        }, Intent.ACTION_DATE_CHANGED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_SCREEN_ON)
        scheduleMidnight()
    }

    private fun scheduleUploads(reset: Boolean = false) {
        circle.schedule(reset)
        global.schedule(reset)
    }

    // A validated connection can return while WorkManager is backing off. Use
    // the same locked upload path without cancelling its durable retry.
    internal fun recoverUploads() {
        refreshDay()
        val day = today.value
        fun recover(sync: suspend () -> Unit, ensureScheduled: () -> Unit) {
            scope.launch {
                try {
                    sync()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    ensureScheduled()
                }
            }
        }
        if (global.pending(day)) recover({ global.sync() }, { global.schedule() })
        for (member in circle.joined.value) {
            val account = circle.account(member.key)
            if (account.pending(day)) recover({ account.sync() }, { account.schedule() })
        }
    }

    private fun scheduleMidnight() {
        midnight?.cancel()
        val now = ZonedDateTime.now()
        val next = now.toLocalDate().plusDays(1).atStartOfDay(now.zone)
        midnight = scope.launch {
            delay(Duration.between(now, next).toMillis().coerceAtLeast(1))
            refreshDay()
            scheduleMidnight()
        }
    }

    fun refreshDay() {
        val day = LocalDate.now()
        if (day != today.value) {
            today.value = day
            stats.selectDay(day.toString())
            scheduleUploads()
        }
    }
}

// Android can announce Wi-Fi before it has internet (for example, a sign-in portal).
// Ignore repeated capability updates until connectivity is lost or the network changes.
internal class UploadConnectivity(private val online: () -> Unit) : ConnectivityManager.NetworkCallback() {
    private var validated: Network? = null

    override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
        if (capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) {
            if (network != validated) {
                validated = network
                online()
            }
        } else if (validated == network) validated = null
    }

    override fun onLost(network: Network) {
        if (validated == network) validated = null
    }
}

fun listen(context: Context, receiver: BroadcastReceiver, vararg actions: String) {
    val filter = IntentFilter().apply { actions.forEach(::addAction) }
    if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
    else context.registerReceiver(receiver, filter)
}
