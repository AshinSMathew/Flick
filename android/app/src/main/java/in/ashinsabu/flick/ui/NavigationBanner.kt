package `in`.ashinsabu.flick.ui

import android.app.Activity
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.util.Log
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.google.android.gms.ads.*
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import `in`.ashinsabu.flick.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext

private const val MIN_BANNER_WIDTH_DP = 320
private const val MIN_DASHBOARD_HEIGHT_DP = 260

internal fun navigationBannerEligible(
    tab: Int,
    setupComplete: Boolean,
    disclosureResolved: Boolean,
    dashboardReady: Boolean,
    editingLimit: Boolean,
): Boolean = tab in 0..4 && setupComplete && disclosureResolved && dashboardReady && !editingLimit

internal class AdConsent {
    private enum class Stage { NEW, UPDATING, CHECK_FORM, SHOWING, COMPLETE, FAILED }

    private var stage by mutableStateOf(Stage.NEW)
    private var consentInfo: ConsentInformation? = null

    var privacyOptionsRequired by mutableStateOf(false)
        private set
    var privacyOptionsError by mutableStateOf(false)
        private set

    val showingForm get() = stage == Stage.SHOWING
    val canRequestAds get() = stage == Stage.COMPLETE && consentInfo?.canRequestAds() == true

    private fun transitionTo(next: Stage) {
        privacyOptionsRequired = consentInfo?.privacyOptionsRequirementStatus ==
            ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
        stage = next
    }

    @Composable
    fun Refresh(activity: Activity) {
        LaunchedEffect(Unit) {
            if (stage == Stage.FAILED) stage = Stage.NEW
        }
        // Recheck Home visibility through composition before presenting a delayed consent form.
        LaunchedEffect(stage) {
            try {
                when (stage) {
                    Stage.NEW -> requestUpdate(activity)
                    Stage.CHECK_FORM -> showConsentForm(activity)
                    else -> Unit
                }
            } catch (_: RuntimeException) {
                stage = Stage.FAILED
            }
        }
    }

    private fun requestUpdate(activity: Activity) {
        stage = Stage.UPDATING
        val info = UserMessagingPlatform.getConsentInformation(activity)
        consentInfo = info
        info.requestConsentInfoUpdate(
            activity,
            ConsentRequestParameters.Builder().build(),
            { transitionTo(Stage.CHECK_FORM) },
            { transitionTo(Stage.FAILED) },
        )
    }

    private fun showConsentForm(activity: Activity) {
        stage = Stage.SHOWING
        UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { error ->
            transitionTo(if (error == null) Stage.COMPLETE else Stage.FAILED)
        }
    }

    fun showPrivacyOptions(activity: Activity) {
        stage = Stage.SHOWING
        privacyOptionsError = false
        try {
            UserMessagingPlatform.showPrivacyOptionsForm(activity) { error ->
                privacyOptionsError = error != null
                transitionTo(if (privacyOptionsError) Stage.FAILED else Stage.COMPLETE)
            }
        } catch (_: RuntimeException) {
            privacyOptionsError = true
            stage = Stage.FAILED
        }
    }
}

@Composable
internal fun AdPrivacyOptions(consent: AdConsent) {
    if (!consent.privacyOptionsRequired) return
    val activity = LocalActivity.current ?: return
    OutlinedButton(
        onClick = { consent.showPrivacyOptions(activity) },
        enabled = !consent.showingForm,
    ) {
        Text("Ad privacy options")
    }
    if (consent.privacyOptionsError) Body("Unable to open ad privacy options. Please try again.")
}

private fun networkAvailability(activity: Activity) = callbackFlow {
    val manager = activity.getSystemService(ConnectivityManager::class.java)
    val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
            trySend(capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED))
        }
        override fun onLost(network: Network) { trySend(false) }
    }
    try {
        manager.registerDefaultNetworkCallback(callback)
    } catch (_: RuntimeException) {
        close()
        return@callbackFlow
    }
    awaitClose { runCatching { manager.unregisterNetworkCallback(callback) } }
}

private var mobileAdsInitialized by mutableStateOf(false)

@Composable
internal fun NavigationBanner(consent: AdConsent) {
    val activity = LocalActivity.current ?: return
    val configuration = LocalConfiguration.current
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val active = lifecycle == Lifecycle.State.RESUMED && LocalWindowInfo.current.isWindowFocused
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val width = maxWidth.value.toInt()
        if (width < MIN_BANNER_WIDTH_DP) return@BoxWithConstraints
        val size = remember(width, configuration.orientation, configuration.screenHeightDp) {
            // The large adaptive replacement reserves more vertical space above the system bar.
            @Suppress("DEPRECATION")
            runCatching { AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(activity, width) }.getOrNull()
        } ?: return@BoxWithConstraints
        if (size.height <= 0 || configuration.screenHeightDp - size.height < MIN_DASHBOARD_HEIGHT_DP) return@BoxWithConstraints
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(Modifier.height(12.dp))
            Box(Modifier.size(width.dp, size.height.dp)) {
                if (active) BannerContent(activity, consent, size)
            }
        }
    }
}

@Composable
private fun BannerContent(activity: Activity, consent: AdConsent, size: AdSize) {
    val connected by remember(activity) { networkAvailability(activity) }.collectAsState(false)
    if (!connected) return

    consent.Refresh(activity)
    if (!consent.canRequestAds) return

    if (!mobileAdsInitialized) {
        LaunchedEffect(activity) {
            val context = activity.applicationContext
            withContext(Dispatchers.IO) {
                try {
                    MobileAds.initialize(context) { mobileAdsInitialized = true }
                } catch (_: RuntimeException) {
                    Log.w("NavigationBanner", "Ad initialization failed")
                }
            }
        }
        return
    }

    key(size) {
        BannerView(activity, size)
    }
}

@Composable
private fun BannerView(activity: Activity, size: AdSize) {
    val banner = remember(activity) { runCatching { AdView(activity) }.getOrNull() } ?: return
    AndroidView(factory = { banner }, modifier = Modifier.fillMaxSize())
    DisposableEffect(banner) {
        try {
            banner.adUnitId = BuildConfig.BANNER_AD_UNIT_ID
            banner.setAdSize(size)
            banner.loadAd(AdRequest.Builder().build())
        } catch (_: RuntimeException) {
            Log.w("NavigationBanner", "Banner request failed")
        }
        onDispose { banner.destroy() }
    }
}
