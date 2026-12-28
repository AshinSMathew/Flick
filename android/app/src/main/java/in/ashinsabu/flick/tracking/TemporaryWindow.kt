package `in`.ashinsabu.flick.tracking

import `in`.ashinsabu.flick.data.Settings

private val shadeActivities = listOf("NotificationShade", "NotificationPanel", "QuickSettings", "QuickPanel", "StatusBarShade")

private fun passivePanel(id: String, type: String): Boolean {
    val name = type.substringAfterLast('.')
    return name.startsWith("VolumePanel") || name.startsWith("VolumeDialog") ||
        name.startsWith("HeadsUp") || name == "Toast" ||
        (id != "com.android.settings" && shadeActivities.any { name.contains(it, ignoreCase = true) }) ||
        (id == "com.samsung.android.app.soundassistant" && !name.endsWith("Activity")) ||
        // One UI can report this container after the feed regains focus.
        (id == "com.sec.android.app.launcher" && type == "android.widget.FrameLayout")
}

internal fun isTemporaryWindow(id: String, className: String, keyboard: String?): Boolean {
    val name = className.substringAfterLast('.')
    return passivePanel(id, className) || name.endsWith("Dialog") || name.startsWith("PopupWindow") ||
        name == "SoftInputWindow" || (!name.endsWith("Activity") && (id == keyboard || systemPanelHost(id)))
}

// A saved app selection must never override a protected package.
private val paymentPackages = setOf(
    "com.google.android.apps.nbu.paisa.user", "com.google.android.apps.walletnfcrel",
    "com.phonepe.app", "net.one97.paytm", "in.org.npci.upiapp", "com.samsung.android.spay",
)

private fun systemPanelHost(id: String) = id == "android" || id.endsWith(".systemui")

internal fun restrictedWindow(id: String, type: String): Boolean =
    id in paymentPackages || id == "com.android.settings" || id == "com.android.vending" ||
        id.endsWith(".permissioncontroller") || id.endsWith(".packageinstaller") ||
        id.endsWith(".installer") || type.contains("GrantPermissions") ||
        type.endsWith("PermissionDialog") || type.endsWith("ResolverActivity") ||
        type.contains("Biometric", true) || type.contains("Keyguard", true) ||
        type.contains("Fingerprint", true) || type.contains("Credential", true) ||
        type.contains("AuthDialog", true)

internal fun sensitiveWindow(id: String, type: String = "") =
    systemPanelHost(id) || restrictedWindow(id, type)

internal enum class WindowKind { App, Panel, Dialog, Restricted }

internal fun classifyWindow(id: String, type: String, keyboard: String?, password: Boolean): WindowKind {
    if (password || restrictedWindow(id, type)) return WindowKind.Restricted
    // These presentations can disappear silently. Keep the existing counter in place.
    if (passivePanel(id, type)) return WindowKind.Panel
    // Unknown system containers may host protected prompts. Wait for evidence of a return.
    if (id.isEmpty() || systemPanelHost(id) || isTemporaryWindow(id, type, keyboard)) return WindowKind.Dialog
    return WindowKind.App
}

internal data class CounterWindow(
    val confirmed: String? = null,
    val window: Int = -1,
    val pane: String? = null,
    val kind: WindowKind = WindowKind.App,
    val temporaryOwner: String? = null,
    val temporaryWindow: Int = -1,
) {
    val suppressed get() = kind == WindowKind.Dialog || kind == WindowKind.Restricted

    fun selected(settings: Settings?): String? = confirmed?.takeIf { it in settings?.apps.orEmpty() }

    fun visibleApp(settings: Settings?, connected: Boolean, unlocked: Boolean): String? {
        if (!connected || !unlocked || suppressed || settings == null || !settings.overlay ||
            !settings.tracking || !settings.onboarding || settings.accessibilityConsent != true) return null
        // Pause keeps the existing in-counter Resume action accessible.
        return selected(settings)?.takeUnless { sensitiveWindow(it) }
    }

    fun enter(id: String, number: Int, name: String, next: WindowKind): CounterWindow {
        if (next == WindowKind.App) return CounterWindow(id, number, name)
        if (kind == WindowKind.Restricted && next != WindowKind.Restricted) return this
        if (suppressed && next == WindowKind.Panel) return this
        // A nested dialog cannot prove dismissal of the one underneath.
        val nested = suppressed && (temporaryOwner != id || temporaryWindow != number)
        return copy(kind = next, temporaryOwner = id, temporaryWindow = if (nested) -1 else number)
    }

    fun dismiss(id: String, number: Int): CounterWindow =
        if (kind != WindowKind.Restricted && number >= 0 && number == temporaryWindow &&
            temporaryOwner == id && (id != confirmed || number != window))
            CounterWindow(confirmed, window, pane)
        else this

    fun acceptsReturn(id: String, number: Int, focused: Boolean): Boolean {
        if (confirmed != null && confirmed != id) return false
        if (kind == WindowKind.Restricted &&
            (!focused || temporaryOwner in paymentPackages || number < 0 || number == temporaryWindow)) return false
        if (temporaryOwner == id && (number < 0 || number == temporaryWindow)) return false
        return true
    }
}
