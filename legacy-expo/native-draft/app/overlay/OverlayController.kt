package com.scrollmeter.app.overlay

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.util.Log
import android.view.*
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.scrollmeter.app.R
import com.scrollmeter.app.data.Settings
import com.scrollmeter.app.data.WidgetPosition
import com.scrollmeter.app.formatDistance
import com.scrollmeter.app.tracking.DisplayMeasurement
import kotlin.math.hypot
import kotlin.math.roundToInt

class OverlayController(
    private val context: Context,
    private val display: DisplayMeasurement,
    private val savePosition: (WidgetPosition) -> Unit,
    hide: () -> Unit,
    pause: () -> Unit,
    open: () -> Unit
) {
    private val wm = context.getSystemService(WindowManager::class.java)
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val white = Color.rgb(245, 245, 245)
    private val secondary = Color.rgb(173, 185, 174)
    private val accent = Color.rgb(184, 243, 107)
    private val root = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(20f).toFloat()
            setColor(Color.rgb(16, 18, 16))
            setStroke(dp(1f), Color.rgb(43, 50, 44))
        }
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    }
    private val header = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        isClickable = true
    }
    private val icon = ImageView(context).apply { setImageResource(R.mipmap.ic_launcher_round) }
    private val distance = label(white).apply { setTypeface(Typeface.DEFAULT, Typeface.BOLD) }
    private val dot = View(context).apply {
        background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(accent) }
    }
    private val details = label(secondary)
    private val panel = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        visibility = View.GONE
        setPadding(dp(14f), 0, dp(14f), dp(8f))
    }
    private val params = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
        PixelFormat.TRANSLUCENT
    ).apply {
        gravity = Gravity.TOP or Gravity.LEFT
        title = "Scroll Meter"
        if (Build.VERSION.SDK_INT >= 30) fitInsetsTypes = 0
    }
    private var position: WidgetPosition? = null
    private var storedPosition: WidgetPosition? = null
    private var size = 0f
    private var dragging = false
    private var dragOriginX = 0
    private var dragOriginY = 0
    private var touchX = 0f
    private var touchY = 0f
    private var failed = false
    var visible = false
        private set

    init {
        header.addView(icon)
        header.addView(distance)
        header.addView(dot)
        root.addView(header)
        panel.addView(details)
        panel.addView(action("Pause tracking", pause))
        panel.addView(action("Open Scroll Meter", open))
        panel.addView(action("Minimize") { expand(false) })
        panel.addView(action("Hide widget", hide))
        root.addView(panel)
        header.setOnClickListener { expand(panel.visibility != View.VISIBLE) }
        header.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    touchX = event.rawX
                    touchY = event.rawY
                    dragOriginX = params.x
                    dragOriginY = params.y
                    dragging = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - touchX
                    val dy = event.rawY - touchY
                    if (hypot(dx, dy) > slop) dragging = true
                    if (dragging) move(dragOriginX + dx.roundToInt(), dragOriginY + dy.roundToInt())
                }
                MotionEvent.ACTION_UP -> {
                    if (dragging) {
                        val safe = display.safeBounds()
                        val left = originX(safe.left)
                        val top = originY(safe.top)
                        val x = fraction(params.x - left, safe.width() - root.measuredWidth)
                        val y = fraction(params.y - top, safe.height() - root.measuredHeight)
                        position = WidgetPosition(x, y)
                        savePosition(WidgetPosition(x, y))
                    } else view.performClick()
                    dragging = false
                }
                MotionEvent.ACTION_CANCEL -> {
                    dragging = false
                    place()
                }
            }
            true
        }
    }

    fun show(settings: Settings, app: String, today: Long, inApp: Long) {
        val formatted = formatDistance(today)
        val changedText = distance.text.toString() != formatted
        if (changedText) distance.text = formatted
        val summary = "Today  $formatted\n$app  ${formatDistance(inApp)}"
        if (details.text.toString() != summary) details.text = summary
        val resized = size != settings.size
        if (resized) resize(settings.size)
        root.alpha = settings.opacity
        val moved = storedPosition != settings.position
        if (moved) {
            position = settings.position
            storedPosition = settings.position
        }
        if (failed) return
        if (!visible) {
            place()
            try {
                wm.addView(root, params)
                visible = true
            } catch (e: RuntimeException) {
                failed = true
                Log.w("ScrollMeter", "Floating widget could not be attached", e)
            }
        } else if (!dragging && (changedText || moved || resized || panel.visibility == View.VISIBLE)) {
            place()
        }
    }

    fun remove() {
        failed = false
        if (!visible) return
        try {
            wm.removeViewImmediate(root)
        } catch (e: RuntimeException) {
            Log.w("ScrollMeter", "Floating widget could not be detached", e)
        } finally {
            visible = false
            dragging = false
            panel.visibility = View.GONE
        }
    }

    fun reposition() { if (visible) place() }

    private fun resize(value: Float) {
        size = value
        val iconSize = dp(19f * value)
        val dotSize = dp(5f * value)
        icon.layoutParams = LinearLayout.LayoutParams(iconSize, iconSize)
        dot.layoutParams = LinearLayout.LayoutParams(dotSize, dotSize)
        distance.textSize = 14f * value
        distance.setPadding(dp(7f), 0, dp(8f), 0)
        header.setPadding(dp(9f * value), dp(7f * value), dp(10f * value), dp(7f * value))
    }

    private fun expand(expanded: Boolean) {
        panel.animate().cancel()
        panel.visibility = if (expanded) View.VISIBLE else View.GONE
        if (expanded) {
            panel.alpha = 0.6f
            panel.animate().alpha(1f).setDuration(110).start()
        }
        place()
    }

    private fun place() {
        val safe = display.safeBounds()
        root.measure(
            View.MeasureSpec.makeMeasureSpec(safe.width().coerceAtLeast(0), View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(safe.height().coerceAtLeast(0), View.MeasureSpec.AT_MOST)
        )
        val xRange = (safe.width() - root.measuredWidth).coerceAtLeast(0)
        val yRange = (safe.height() - root.measuredHeight).coerceAtLeast(0)
        val x = position?.let { (it.x * xRange).roundToInt() } ?: (xRange - dp(12f))
        val y = position?.let { (it.y * yRange).roundToInt() } ?: dp(52f)
        move(originX(safe.left) + x, originY(safe.top) + y)
    }

    private fun move(x: Int, y: Int) {
        val safe = display.safeBounds()
        val left = originX(safe.left)
        val top = originY(safe.top)
        val nextX = x.coerceIn(left, left + (safe.width() - root.measuredWidth).coerceAtLeast(0))
        val nextY = y.coerceIn(top, top + (safe.height() - root.measuredHeight).coerceAtLeast(0))
        if (nextX == params.x && nextY == params.y) return
        params.x = nextX
        params.y = nextY
        if (visible) {
            try {
                wm.updateViewLayout(root, params)
            } catch (e: RuntimeException) {
                Log.w("ScrollMeter", "Floating widget layout could not be updated", e)
                remove()
                failed = true
            }
        }
    }

    private fun originX(left: Int) = if (Build.VERSION.SDK_INT >= 30) left else 0
    private fun originY(top: Int) = if (Build.VERSION.SDK_INT >= 30) top else 0
    private fun fraction(value: Int, range: Int) = if (range > 0) (value.toFloat() / range).coerceIn(0f, 1f) else 0f
    private fun label(color: Int) = TextView(context).apply { setTextColor(color); textSize = 13f }
    private fun action(title: String, click: () -> Unit) = label(accent).apply {
        text = title
        minHeight = dp(36f)
        gravity = Gravity.CENTER_VERTICAL
        setOnClickListener { click() }
    }
    private fun dp(value: Float) = (value * context.resources.displayMetrics.density).roundToInt()
}
