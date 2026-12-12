package com.anonymous.scrollmeter.tracking

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TemporaryWindowTest {
    private val keyboard = "com.example.keyboard"

    @Test fun volumeControlsAndTemporaryPanelsPreserveTheApp() {
        for ((id, name) in listOf(
            "com.android.systemui" to "android.widget.FrameLayout",
            "com.android.systemui" to "com.android.systemui.volume.VolumeDialogImpl",
            "com.samsung.android.app.soundassistant" to "android.view.ViewGroup",
            "com.vendor.audio" to "vendor.VolumePanelView",
            "android" to "android.widget.Toast",
            "com.instagram.android" to "android.app.AlertDialog",
            "com.google.android.youtube" to "android.widget.PopupWindow",
            keyboard to "android.inputmethodservice.SoftInputWindow",
        )) assertTrue(name, isTemporaryWindow(id, name, keyboard))
    }

    @Test fun shadeAndQuickSettingsDoNotReplaceTheTrackedApp() {
        for (name in listOf("NotificationShadeActivity", "NotificationPanelActivity",
            "QuickSettingsActivity", "QuickPanelActivity", "NotificationShadeWindowView")) {
            assertTrue(isTemporaryWindow("com.android.systemui", "com.android.systemui.shade.$name", keyboard))
        }
        assertFalse(isTemporaryWindow("com.android.settings", "QuickSettingsActivity", keyboard))
    }

    @Test fun appSwitchesStillReplaceTheForegroundWindow() {
        for (id in listOf("com.instagram.android", "com.google.android.youtube",
            "com.android.settings", "com.android.systemui", keyboard)) {
            assertFalse(id, isTemporaryWindow(id, "example.MainActivity", keyboard))
        }
        assertFalse(isTemporaryWindow("com.example.launcher", "Launcher", null))
    }
}
