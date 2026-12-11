package com.anonymous.scrollmeter.tracking

import android.content.Context
import android.content.res.Configuration
import android.graphics.Rect
import android.os.Build
import android.util.DisplayMetrics
import android.view.Surface
import android.view.WindowInsets
import android.view.WindowManager
import kotlin.math.roundToInt

data class DisplayInfo(val frame: Rect, val ydpi: Float, val landscape: Boolean)

@Suppress("DEPRECATION")
fun measureDisplay(context: Context, wm: WindowManager): DisplayInfo {
    val metrics = DisplayMetrics()
    val display = wm.defaultDisplay
    display.getRealMetrics(metrics)
    val frame = if (Build.VERSION.SDK_INT >= 30) {
        val window = wm.maximumWindowMetrics
        val insets = window.windowInsets.getInsetsIgnoringVisibility(
            WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
        )
        Rect(window.bounds).apply {
            left += insets.left
            top += insets.top
            right -= insets.right
            bottom -= insets.bottom
        }
    } else {
        val usable = DisplayMetrics()
        display.getMetrics(usable)
        // Before window metrics were introduced, the app-area size excludes navigation
        // decor but cannot report status-bar insets from a service without a window.
        val statusBarEstimate = (24 * metrics.density).roundToInt()
        val safe = Rect(0, statusBarEstimate, usable.widthPixels,
            usable.heightPixels.coerceAtLeast(statusBarEstimate))
        if (Build.VERSION.SDK_INT >= 29) {
            display.cutout?.let { cutout ->
                safe.left = cutout.safeInsetLeft
                safe.top = maxOf(safe.top, cutout.safeInsetTop)
                safe.right = minOf(safe.right, metrics.widthPixels - cutout.safeInsetRight)
                safe.bottom = minOf(safe.bottom, metrics.heightPixels - cutout.safeInsetBottom)
                    .coerceAtLeast(safe.top)
            }
        }
        safe
    }
    val landscape = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val sideways = display.rotation == Surface.ROTATION_90 || display.rotation == Surface.ROTATION_270
    val mode = display.mode
    val nativeHeight = if (sideways) mode.physicalWidth else mode.physicalHeight
    val physicalDpi = if (sideways) metrics.xdpi else metrics.ydpi
    val verticalDpi = physicalDpi * (metrics.heightPixels.toFloat() / nativeHeight.coerceAtLeast(1))
    return DisplayInfo(frame, verticalDpi, landscape)
}
