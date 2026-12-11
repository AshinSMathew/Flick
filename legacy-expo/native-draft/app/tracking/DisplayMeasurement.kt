package com.scrollmeter.app.tracking

import android.content.Context
import android.graphics.Rect
import android.os.Build
import android.util.DisplayMetrics
import android.view.Surface
import android.view.WindowInsets
import android.view.WindowManager

@Suppress("DEPRECATION")
class DisplayMeasurement(context: Context) {
    private val manager = context.getSystemService(WindowManager::class.java)

    fun safeBounds(): Rect {
        if (Build.VERSION.SDK_INT >= 30) {
            val metrics = manager.currentWindowMetrics
            val insets = metrics.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
            )
            return Rect(metrics.bounds).apply {
                left += insets.left
                top += insets.top
                right -= insets.right
                bottom -= insets.bottom
            }
        }
        return Rect().also { manager.defaultDisplay.getRectSize(it) }
    }

    fun screen(calibrationCm: Double?): ScreenMeasurement {
        val display = manager.defaultDisplay
        val logical = DisplayMetrics().also(display::getRealMetrics)
        val mode = display.mode
        val sideways = display.rotation == Surface.ROTATION_90 || display.rotation == Surface.ROTATION_270
        val nativeHeight = if (sideways) mode.physicalWidth else mode.physicalHeight
        val dpi = logical.ydpi.toDouble() * logical.heightPixels / nativeHeight.coerceAtLeast(1)
        return ScreenMeasurement(safeBounds().height(), dpi, calibrationCm)
    }
}
