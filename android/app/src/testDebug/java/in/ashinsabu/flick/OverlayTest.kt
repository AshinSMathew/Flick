package `in`.ashinsabu.flick

import android.app.Application
import android.graphics.Rect
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import `in`.ashinsabu.flick.data.Settings
import `in`.ashinsabu.flick.overlay.OverlayController
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class OverlayTest {
    @Test fun unexpectedDetachRestoresOneCounterAtSavedPosition() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val wm = app.getSystemService(WindowManager::class.java)
        var active: View? = null
        var recoveries = 0
        val windows = object : WindowManager by wm {
            override fun addView(view: View, params: ViewGroup.LayoutParams) {
                assertNull(active)
                wm.addView(view, params)
                active = view
            }

            override fun removeViewImmediate(view: View) {
                wm.removeViewImmediate(view)
                active = null
            }
        }
        val controller = OverlayController(app, windows, { recoveries++ }, { _, _ -> }, {}, {})
        val prefs = Settings(x = .24f, y = .6f, size = 1.2f, opacity = .7f)
        fun render() = controller.render(prefs, Rect(0, 0, 1080, 1920), "Test", 4560000, 1200000)
        assertTrue(render())
        shadowOf(Looper.getMainLooper()).idle()
        val first = requireNotNull(active)
        val bounds = first.layoutParams as WindowManager.LayoutParams
        assertTrue(render())
        assertSame(first, active)
        windows.removeViewImmediate(first)
        assertEquals(1, recoveries)
        assertFalse(controller.visible)
        assertTrue(render())
        val restored = active as LinearLayout
        val position = restored.layoutParams as WindowManager.LayoutParams
        assertNotSame(first, restored)
        assertEquals(bounds.x, position.x)
        assertEquals(bounds.y, position.y)
        assertEquals(bounds.width, position.width)
        assertEquals(.7f, restored.alpha, .001f)
        val handle = restored.getChildAt(0) as LinearLayout
        assertEquals(formatDistance(4560000), (handle.getChildAt(1) as TextView).text)
        controller.remove()
        controller.remove()
        assertNull(active)
        assertEquals(1, recoveries)
    }
}
