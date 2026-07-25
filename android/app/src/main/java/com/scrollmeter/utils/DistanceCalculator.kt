package com.scrollmeter.utils

import android.content.Context
import android.util.DisplayMetrics

object DistanceCalculator {

    // Average swipe covers ~70-85% of screen height for short-form video
    private const val SWIPE_COVERAGE_RATIO = 0.78

    /**
     * Get the physical distance in meters for a single vertical swipe on this device.
     * We use the screen physical height in inches × 0.0254 (meters per inch) × swipe coverage.
     */
    fun metersPerSwipe(context: Context): Double {
        val displayMetrics = context.resources.displayMetrics
        val screenHeightPx = displayMetrics.heightPixels.toDouble()
        val densityDpi = displayMetrics.densityDpi.toDouble()

        // Physical height in inches
        val screenHeightInches = screenHeightPx / densityDpi

        // Convert to meters and apply ratio
        return screenHeightInches * 0.0254 * SWIPE_COVERAGE_RATIO
    }

    /**
     * Format a distance in meters into a human-readable string.
     */
    fun formatDistance(meters: Double): String {
        return when {
            meters >= 1_000_000 -> String.format("%.2f Mm", meters / 1_000_000)
            meters >= 1_000 -> String.format("%.2f km", meters / 1_000)
            else -> String.format("%.1f m", meters)
        }
    }

    /**
     * Map an accessibilityEvent scrollY delta to meters.
     * For TYPE_VIEW_SCROLLED the deltas can be used to scale accurately.
     */
    fun scrollDeltaToMeters(context: Context, scrollDeltaPx: Int): Double {
        if (scrollDeltaPx <= 0) return 0.0
        val displayMetrics: DisplayMetrics = context.resources.displayMetrics
        val dpi = displayMetrics.densityDpi.toDouble()
        val scrollInches = scrollDeltaPx / dpi
        return scrollInches * 0.0254
    }
}
