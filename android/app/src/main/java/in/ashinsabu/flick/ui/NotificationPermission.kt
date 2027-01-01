package `in`.ashinsabu.flick.ui

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import `in`.ashinsabu.flick.FlickApp
import `in`.ashinsabu.flick.NOTICES

private const val HANDLED = "notificationPermissionHandled"

// Called on the main thread. Reserve the single attempt before opening Android's
// dialog so recreation, dismissal and a system-blocked request cannot repeat it.
internal fun Activity.claimNotificationRequest(): Boolean {
    if (Build.VERSION.SDK_INT < 33) return false
    val history = getSharedPreferences(NOTICES, Activity.MODE_PRIVATE)
    if (history.getBoolean(HANDLED, false)) return false
    history.edit().putBoolean(HANDLED, true).apply()
    val permission = Manifest.permission.POST_NOTIFICATIONS
    return checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED &&
        // Older versions could ask when saving distance limits.
        !shouldShowRequestPermissionRationale(permission)
}

@Composable
internal fun notificationPermissionSettled(app: FlickApp, ready: Boolean): Boolean {
    if (Build.VERSION.SDK_INT < 33) return true
    val activity = LocalActivity.current ?: return true
    var settled by remember { mutableStateOf(app.notices.history.getBoolean(HANDLED, false)) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        settled = true
        if (granted) {
            app.announcements.refresh()
            app.limitNotifier.refreshPermission()
        }
    }
    if (!settled) {
        val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
        val focused = LocalWindowInfo.current.isWindowFocused
        if (ready && focused && lifecycle == Lifecycle.State.RESUMED) {
            LaunchedEffect(activity) {
                withFrameNanos { }
                if (activity.claimNotificationRequest()) launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
                else settled = true
            }
        }
    }
    return settled
}
