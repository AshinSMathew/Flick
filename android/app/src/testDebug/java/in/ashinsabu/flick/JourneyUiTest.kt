package `in`.ashinsabu.flick

import android.Manifest
import android.app.Application
import androidx.test.core.app.ApplicationProvider
import `in`.ashinsabu.flick.ui.canLocate
import `in`.ashinsabu.flick.ui.renderJourney
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class JourneyUiTest {
    @Test fun coarseOnlyAndRevocation() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val shadow = shadowOf(app)
        shadow.denyPermissions(Manifest.permission.ACCESS_COARSE_LOCATION)
        assertFalse(canLocate(app))
        shadow.grantPermissions(Manifest.permission.ACCESS_COARSE_LOCATION)
        assertTrue(canLocate(app))
        shadow.denyPermissions(Manifest.permission.ACCESS_COARSE_LOCATION)
        assertFalse(canLocate(app))
    }

    @Test fun renderOnlyWhileVisibleAndResumed() {
        assertTrue(renderJourney(true,true,false))
        assertFalse(renderJourney(false,true,false))
        assertFalse(renderJourney(true,false,false))
        assertFalse(renderJourney(true,true,true))
    }
}
