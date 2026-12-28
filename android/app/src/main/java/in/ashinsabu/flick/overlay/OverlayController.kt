package `in`.ashinsabu.flick.overlay

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import `in`.ashinsabu.flick.R
import `in`.ashinsabu.flick.data.Settings
import `in`.ashinsabu.flick.formatDistance
import kotlin.math.hypot
import kotlin.math.roundToInt

class OverlayController(
    private val context: Context,
    private val wm: WindowManager,
    private val detached: () -> Unit,
    private val moved: (Float, Float) -> Unit,
    private val pause: () -> Unit,
    private val open: () -> Unit,
) {
    private val accent = Color.rgb(184, 243, 107)
    private var root: LinearLayout? = null
    private lateinit var handle: WidgetHandle
    private lateinit var detail: LinearLayout
    private lateinit var distance: TextView
    private lateinit var indicator: TextView
    private lateinit var appDistance: TextView
    private lateinit var pauseButton: TextView
    private lateinit var params: WindowManager.LayoutParams
    private var safe = Rect()
    private var xFraction = 1f
    private var yFraction = .15f
    private var scale = 1f
    private var savedX = Float.NaN
    private var savedY = Float.NaN
    private var dragging = false
    // addView assigns a parent before the first frame has been attached.
    val visible get() = root?.let { it.isAttachedToWindow || it.parent != null } == true

    fun render(settings: Settings, bounds: Rect, name: String, total: Long, subtotal: Long): Boolean {
        if (root != null && !visible) remove()
        val created = root == null
        if (created) create()
        val view = root ?: return false
        val totalText = formatDistance(total)
        val subtotalText = "$name  ·  " + formatDistance(subtotal)
        val pauseText = if (settings.paused) "Resume tracking" else "Pause tracking"
        val savedPositionChanged = savedX != settings.x || savedY != settings.y
        val layoutChanged = created || safe != bounds || scale != settings.size ||
            (!dragging && savedPositionChanged) || distance.text != totalText ||
            (detail.visibility == View.VISIBLE && (appDistance.text != subtotalText || pauseButton.text != pauseText))
        safe = Rect(bounds)
        scale = settings.size.coerceIn(.8f, 1.3f)
        if (!dragging && (created || savedPositionChanged)) {
            xFraction = settings.x
            yFraction = settings.y
            savedX = settings.x
            savedY = settings.y
        }
        view.alpha = settings.opacity.coerceIn(.55f, 1f)
        if (distance.text != totalText) distance.text = totalText
        if (layoutChanged) {
            distance.textSize = 15f * scale
            handle.minimumHeight = dp((40 * scale).roundToInt().coerceAtLeast(48))
        }
        indicator.setTextColor(if (settings.paused) Color.LTGRAY else accent)
        indicator.contentDescription = if (settings.paused) "Tracking paused" else "Tracking enabled"
        if (appDistance.text != subtotalText) appDistance.text = subtotalText
        if (pauseButton.text != pauseText) pauseButton.text = pauseText
        return try {
            val changed = if (layoutChanged) position() else false
            if (created) wm.addView(view, params)
            else if (changed) wm.updateViewLayout(view, params)
            true
        } catch (failure: RuntimeException) {
            Log.w("Flick", "Unable to show accessibility overlay")
            remove()
            false
        }
    }

    private fun create() {
        params = WindowManager.LayoutParams(
            -2, -2, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            // Drag fractions are physical X coordinates, including on RTL devices.
            gravity = Gravity.TOP or Gravity.getAbsoluteGravity(Gravity.START, View.LAYOUT_DIRECTION_LTR)
            if (Build.VERSION.SDK_INT >= 30) {
                setFitInsetsTypes(0)
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            }
            setTitle("Flick counter")
        }
        val view = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(Color.rgb(20, 23, 20))
                cornerRadius = dp(20).toFloat()
                setStroke(dp(1), Color.rgb(48, 57, 48))
            }
            elevation = dp(4).toFloat()
            isFocusable = false
        }
        root = view
        view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = Unit
            override fun onViewDetachedFromWindow(v: View) {
                // remove() clears root first, so an intentional hide stays hidden.
                if (root === v) {
                    // The old parent may still be set during this callback.
                    root = null
                    dragging = false
                    detail.animate().cancel()
                    detached()
                }
            }
        })
        handle = WidgetHandle(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(6), dp(12), dp(6))
            minimumHeight = dp(40)
        }
        view.addView(handle)
        handle.addView(ImageView(context).apply {
            setImageResource(R.mipmap.ic_launcher_round)
        }, LinearLayout.LayoutParams(dp(22), dp(22)))
        distance = label("", 15f).apply {
            setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(7), 0, dp(8), 0)
        }
        handle.addView(distance)
        indicator = label("●", 8f)
        handle.addView(indicator)
        detail = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, dp(12), dp(8))
            visibility = View.GONE
        }
        view.addView(detail)
        detail.addView(label("TODAY’S TOTAL ABOVE", 10f).apply { setTextColor(accent) })
        appDistance = label("", 13f)
        detail.addView(appDistance)
        pauseButton = action("Pause tracking", pause)
        action("Minimize") { expand(false) }
        action("Open Flick", open)

        handle.setOnClickListener { expand(detail.visibility != View.VISIBLE) }
        val slop = ViewConfiguration.get(context).scaledTouchSlop
        var startX = 0f
        var startY = 0f
        var originX = 0
        var originY = 0
        handle.setOnTouchListener { target, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = event.rawX
                    startY = event.rawY
                    originX = params.x
                    originY = params.y
                    dragging = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - startX
                    val dy = event.rawY - startY
                    if (hypot(dx, dy) > slop) dragging = true
                    if (dragging) {
                        val roomX = (safe.width() - view.width).coerceAtLeast(0)
                        val roomY = (safe.height() - view.height).coerceAtLeast(0)
                        xFraction = if (roomX == 0) 0f else
                            ((originX + dx - safe.left) / roomX).coerceIn(0f, 1f)
                        yFraction = if (roomY == 0) 0f else
                            ((originY + dy - safe.top) / roomY).coerceIn(0f, 1f)
                        updatePosition()
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (dragging) moved(xFraction, yFraction)
                    else if (event.actionMasked == MotionEvent.ACTION_UP) target.performClick()
                    dragging = false
                }
            }
            true
        }
    }

    private fun label(value: String, sp: Float) = TextView(context).apply {
        text = value
        textSize = sp
        setTextColor(Color.WHITE)
        setSingleLine()
    }

    private fun action(value: String, click: () -> Unit): TextView = label(value, 13f).apply {
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(40)
        setOnClickListener { click() }
        detail.addView(this)
    }

    private fun expand(expanded: Boolean) {
        detail.visibility = if (expanded) View.VISIBLE else View.GONE
        if (expanded) {
            detail.alpha = 0f
            detail.animate().alpha(1f).setDuration(130).start()
        } else {
            detail.animate().cancel()
        }
        updatePosition()
    }

    private fun position(): Boolean {
        val view = root ?: return false
        val width = View.MeasureSpec.makeMeasureSpec(safe.width().coerceAtLeast(0), View.MeasureSpec.AT_MOST)
        val height = View.MeasureSpec.makeMeasureSpec(safe.height().coerceAtLeast(0), View.MeasureSpec.AT_MOST)
        view.measure(width, height)
        val widthPx = view.measuredWidth
        val heightPx = view.measuredHeight
        val x = safe.left + ((safe.width() - widthPx).coerceAtLeast(0) * xFraction).roundToInt()
        val y = safe.top + ((safe.height() - heightPx).coerceAtLeast(0) * yFraction).roundToInt()
        val changed = params.width != widthPx || params.height != heightPx || params.x != x || params.y != y
        params.width = widthPx
        params.height = heightPx
        params.x = x
        params.y = y
        return changed
    }

    private fun updatePosition() {
        val view = root ?: return
        try {
            if (position()) wm.updateViewLayout(view, params)
        } catch (failure: RuntimeException) {
            Log.w("Flick", "Unable to reposition accessibility overlay")
            remove()
            detached()
        }
    }

    fun remove() {
        val view = root ?: return
        root = null
        dragging = false
        detail.animate().cancel()
        try {
            if (view.isAttachedToWindow || view.parent != null) wm.removeViewImmediate(view)
        } catch (failure: RuntimeException) {
            Log.w("Flick", "Unable to remove accessibility overlay")
        }
    }

    private fun dp(value: Int) = (value * context.resources.displayMetrics.density).roundToInt()
}

private class WidgetHandle(context: Context) : LinearLayout(context) {
    override fun performClick(): Boolean = super.performClick()
}
