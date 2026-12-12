package com.anonymous.scrollmeter.tracking

import kotlin.math.abs
import kotlin.math.roundToLong

data class ScrollSample(
    val window: Int,
    val container: String,
    val time: Long,
    val dx: Int?,
    val dy: Int?,
    val x: Int,
    val y: Int,
    val maxY: Int,
    val from: Int,
    val to: Int,
    val count: Int,
    val pager: Boolean = false,
    val shorts: Boolean = false,
    val youtube: Boolean = false,
)

data class Measurement(val pixels: Long, val page: Pair<Int, Int>? = null, val delta: Long? = null)

internal fun canMeasure(
    enabled: Boolean,
    paused: Boolean,
    foreground: String?,
    window: Int,
    packageId: String,
    eventWindow: Int,
): Boolean = enabled && !paused && foreground == packageId && window == eventWindow

class ScrollDetector {
    private var previous: ScrollSample? = null
    private var settledPage: ScrollSample? = null
    private val recent = LinkedHashSet<ScrollSample>()
    private var lastTime = 0L
    private var youtubeListTime: Long? = null

    fun reset() {
        previous = null
        settledPage = null
        recent.clear()
        lastTime = 0L
        youtubeListTime = null
    }

    fun accept(sample: ScrollSample, viewport: Int): Measurement? {
        if (viewport <= 0 || sample.time <= 0 || sample.time < lastTime || !recent.add(sample)) return null
        lastTime = sample.time
        if (recent.size > 32) recent.remove(recent.first())
        // Shorts mirrors each list delta on two parents. Their positions wrap at
        // the page boundary, so even the sign can differ from the real motion.
        if (sample.youtube && sample.maxY <= 0 && sample.count < 0) {
            when (sample.container.substringAfterLast('.')) {
                "RecyclerView" -> youtubeListTime = sample.time
                "FrameLayout", "ViewGroup" -> {
                    val last = youtubeListTime
                    if (last != null && sample.time - last in 0L..250L) return null
                }
            }
        }
        val prior = previous?.takeIf {
            it.window == sample.window && it.container == sample.container &&
                sample.container.isNotBlank() && it.pager == sample.pager
        }
        if (prior == null) settledPage = null
        previous = sample

        val vertical = sample.dy?.takeIf { it != -1 }
        val horizontal = sample.dx?.takeIf { it != -1 }
        val comparableOffset = prior?.takeIf {
            validOffset(it) && validOffset(sample) && it.maxY == sample.maxY &&
                it.count == sample.count && sample.time - it.time <= 2_000
        }
        val observedX = horizontal?.toLong() ?: offsetChange(prior?.x, sample.x) ?: 0L
        val offsetY = comparableOffset?.let { sample.y.toLong() - it.y }
        val observedY = vertical?.toLong() ?: offsetY
        if (observedX != 0L && abs(observedX) >= abs(observedY ?: 0L)) {
            settledPage = null
            return null
        }

        val singlePage = sample.from == sample.to && sample.from >= 0 &&
            (sample.from < sample.count || (sample.shorts && sample.count <= 0))
        if (sample.pager) {
            if (singlePage) {
                val old = settledPage
                if (old == null || (old.count != sample.count && !sample.shorts)) {
                    settledPage = sample
                    return null
                }
                val pageChange = sample.from.toLong() - old.from
                if (pageChange == 0L) return null
                // When the pager exposes positions, require an adjacent page-sized move.
                // The display viewport is an estimate, so tolerate an inset content area.
                if (validOffset(old) && validOffset(sample)) {
                    val travelPerPage = (sample.y.toLong() - old.y) / pageChange
                    if ((!sample.shorts && old.maxY != sample.maxY) || travelPerPage !in (viewport * 3L / 4)..(viewport * 5L / 4)) {
                        return null
                    }
                }
                settledPage = sample
                if (abs(pageChange) > 1 && (!validOffset(old) || !validOffset(sample))) return null
                return Measurement(viewport.toLong() * abs(pageChange), old.from to sample.from)
            }
            if (settledPage != null) return null
        }

        if (offsetY == 0L) return null
        val delta = observedY ?: return null
        if (vertical == null) {
            if (abs(delta) > viewport) return null
            if (sample.y == 0 && abs(delta) > viewport / 4 && sample.from != comparableOffset?.from) return null
        }
        return abs(delta).takeIf { it in 1..(viewport * 3L) }?.let { Measurement(it, delta = delta) }
    }

    private fun validOffset(sample: ScrollSample) = sample.maxY > 0 && sample.y in 0..sample.maxY

    private fun offsetChange(before: Int?, after: Int): Long? =
        if (before != null && before >= 0 && after >= 0) after.toLong() - before else null
}

fun toMicrometres(pixels: Long, viewport: Int, ydpi: Float, calibratedCm: Double?): Long? {
    if (pixels <= 0 || viewport <= 0) return null
    val micrometresPerPixel = if (calibratedCm != null && calibratedCm in 4.0..40.0) {
        calibratedCm * 10_000 / viewport
    } else {
        if (!ydpi.isFinite() || ydpi !in 45f..1_500f) return null
        val heightCm = viewport * 2.54 / ydpi
        if (heightCm !in 3.0..60.0) return null
        25_400.0 / ydpi
    }
    return (pixels * micrometresPerPixel).roundToLong()
}
