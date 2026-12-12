package com.anonymous.scrollmeter.tracking

internal fun isTemporaryWindow(id: String, className: String, keyboard: String?): Boolean {
    val name = className.substringAfterLast('.')
    if (name == "Toast" || name.endsWith("Dialog") || name.startsWith("PopupWindow") ||
        name.startsWith("VolumePanel") || name.startsWith("VolumeDialog")) return true

    // Some versions of System UI report the expanded shade as an activity.
    if (id == "com.android.systemui" && listOf("NotificationShade", "NotificationPanel",
            "QuickSettings", "QuickPanel", "StatusBarShade").any { name.contains(it, ignoreCase = true) }) return true

    // A keyboard's settings activity, for example, is a real app switch.
    if (name.endsWith("Activity")) return false
    return id == keyboard || id == "android" || id == "com.android.systemui" ||
        id == "com.samsung.android.app.soundassistant"
}
