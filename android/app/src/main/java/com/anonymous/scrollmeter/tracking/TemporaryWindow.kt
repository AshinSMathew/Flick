package com.anonymous.scrollmeter.tracking

private val shadeActivities = listOf("NotificationShade", "NotificationPanel", "QuickSettings", "QuickPanel", "StatusBarShade")

internal fun isTemporaryWindow(id: String, className: String, keyboard: String?): Boolean {
    val name = className.substringAfterLast('.')
    if (name == "Toast" || name.endsWith("Dialog") || name.startsWith("PopupWindow") ||
        name.startsWith("VolumePanel") || name.startsWith("VolumeDialog")) return true

    // One UI reports a launcher container after the underlying app has already
    // regained focus. Only the container is transient, never the Home activity.
    if (id == "com.sec.android.app.launcher" && className == "android.widget.FrameLayout") return true
    if (id == "com.android.systemui") {
        return !name.endsWith("Activity") || shadeActivities.any { name.contains(it, ignoreCase = true) }
    }
    return !name.endsWith("Activity") &&
        (id == keyboard || id == "android" || id == "com.samsung.android.app.soundassistant")
}
