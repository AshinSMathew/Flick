package com.anonymous.scrollmeter.tracking

internal fun isTemporaryWindow(id: String, className: String, keyboard: String?): Boolean {
    val name = className.substringAfterLast('.')
    if (name == "Toast" || name.endsWith("Dialog") || name.startsWith("PopupWindow") ||
        name.startsWith("VolumePanel") || name.startsWith("VolumeDialog")) return true

    // A keyboard's settings activity, for example, is a real app switch.
    if (name.endsWith("Activity")) return false
    return id == keyboard || id == "android" || id == "com.android.systemui" ||
        id == "com.samsung.android.app.soundassistant"
}
