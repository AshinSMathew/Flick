package `in`.ashinsabu.flick.tracking

import `in`.ashinsabu.flick.data.Settings
import org.junit.Assert.*
import org.junit.Test

class CounterWindowTest {
    private val on = Settings(onboarding = true, accessibilityConsent = true, apps = setOf(INSTAGRAM, YOUTUBE))
    private val app = CounterWindow(INSTAGRAM, 10, "FeedActivity")
    private val system = "com.android.systemui"
    private val pay = "com.google.android.apps.nbu.paisa.user"
    private fun CounterWindow.visible() = visibleApp(on, true, true)
    private fun CounterWindow.event(id: String, type: String, number: Int = 42, password: Boolean = false) =
        enter(id, number, type, classifyWindow(id, type, "my.ime", password))

    @Test fun repeatedPanelsPreserveTheFeedEvenWithoutADismissal() {
        var state = app
        for ((id, name) in listOf(system to "VolumeDialogImpl", system to "VolumeDialogImpl",
            "vendor.audio" to "VolumePanelView", system to "NotificationShadeWindowView",
            "vendor.panel" to "QuickSettingsActivity", system to "HeadsUpNotificationView",
            "com.sec.android.app.launcher" to "android.widget.FrameLayout")) {
            state = state.event(id, name)
            assertEquals(INSTAGRAM, state.visible())
            assertEquals(10, state.window)
            assertEquals("FeedActivity", state.pane)
            assertFalse(state.acceptsReturn(id, 42, false))
            assertTrue(state.acceptsReturn(INSTAGRAM, 10, false))
        }
    }

    @Test fun onlyMatchingDismissalsRestoreSuppressedCounter() {
        for ((id, type) in listOf("my.ime" to "SoftInputWindow", "android" to "AlertDialog",
                system to "android.widget.FrameLayout", INSTAGRAM to "PopupWindow")) {
            val hidden = app.event(id, type)
            assertNull(hidden.visible())
            assertEquals(INSTAGRAM, hidden.confirmed)
            assertNull(hidden.dismiss(id, 43).visible())
            assertNull(hidden.dismiss("other", 42).visible())
            assertEquals(app, hidden.dismiss(id, 42))
            assertFalse(hidden.acceptsReturn(id, 42, false))
            assertTrue(hidden.acceptsReturn(INSTAGRAM, 10, true))
            assertTrue(hidden.acceptsReturn(INSTAGRAM, 10, false))
            assertNull(hidden.event("android", "Dialog", 43).dismiss("android", 43).visible())
        }
    }

    @Test fun appSwitchInvalidatesDelayedDismissalsAndBackgroundScroll() {
        val launcher = app.event(system, "AlertDialog").event("launcher", "HomeActivity")
        assertNull(launcher.dismiss(system, 42).visible())
        assertFalse(launcher.acceptsReturn(INSTAGRAM, 10, false))
        assertEquals(YOUTUBE, launcher.event(YOUTUBE, "ShortsActivity").visible())
        assertEquals(INSTAGRAM, launcher.event(INSTAGRAM, "MainActivity").visible())
    }

    @Test fun paymentAndAuthenticationOverrideTemporaryPanels() {
        for (blocked in listOf(app.event(pay, "VolumeDialog"),
                app.event(system, "BiometricPrompt"),
                app.event("com.android.permissioncontroller", "GrantPermissionsActivity"),
                app.event(INSTAGRAM, "EditText", password = true))) {
            assertNull(blocked.dismiss(blocked.temporaryOwner!!, 42).visible())
            assertNull(blocked.event(system, "VolumeDialog").visible())
            assertFalse(blocked.acceptsReturn(INSTAGRAM, 10, false))
            assertFalse(blocked.acceptsReturn(INSTAGRAM, 42, true))
            assertEquals(YOUTUBE, blocked.event(YOUTUBE, "MainActivity").visible())
        }
        assertFalse(app.event(pay, "MainActivity").acceptsReturn(INSTAGRAM, 10, true))
        assertNull(CounterWindow(pay).visibleApp(on.copy(apps = setOf(pay)), true, true))
    }

    @Test fun recoveryRechecksCurrentPreferencesAndLifecycle() {
        assertNull(app.visibleApp(on, false, true))
        assertNull(app.visibleApp(on, true, false))
        assertNull(CounterWindow().visible())
        assertTrue(CounterWindow().acceptsReturn(INSTAGRAM, 10, true))
        for (off in listOf(on.copy(overlay = false), on.copy(accessibilityConsent = false),
            on.copy(onboarding = false), on.copy(tracking = false), on.copy(apps = emptySet()))) {
            assertNull(app.visibleApp(off, true, true))
        }
        assertEquals(INSTAGRAM, app.selected(on.copy(overlay = false)))
        assertEquals(INSTAGRAM, app.visibleApp(on.copy(paused = true), true, true))
        assertEquals(INSTAGRAM, app.visibleApp(on.copy(size = 1.3f, opacity = .55f), true, true))
    }
}
