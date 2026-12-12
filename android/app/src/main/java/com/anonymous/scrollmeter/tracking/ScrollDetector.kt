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
    val youtube: Boolean = false,
    val selected: Boolean = false,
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

internal const val SETTLE_DELAY_MS = 280L

internal enum class ScrollRoute { Ignore, Pixels, Swipe }

class ScrollDetector {
    private var mirroredListAt: Long? = null

    // Shorts can send the same movement through a list and two parent views.
    // Keep the related events together until the swipe has settled.
    internal fun route(sample: ScrollSample, settling: Boolean): ScrollRoute {
        if (sample.youtube && sample.maxY <= 0 && sample.count <= 0) {
            when (sample.container.substringAfterLast('.')) {
                "RecyclerView" -> {
                    mirroredListAt = sample.time
                    return ScrollRoute.Swipe
                }
                "ViewGroup", "FrameLayout" -> {
                    val listTime = mirroredListAt ?: return ScrollRoute.Ignore
                    return if (sample.time - listTime in 0..SETTLE_DELAY_MS) ScrollRoute.Swipe
                    else ScrollRoute.Ignore
                }
            }
        }
        return when {
            sample.pager -> ScrollRoute.Swipe
            settling -> ScrollRoute.Ignore
            else -> ScrollRoute.Pixels
        }
    }

    // The service waits for the snap animation to stop before calling settle().
    private var baseline: ScrollSample? = null
    private var page: ScrollSample? = null
    private var source: String? = null
    private var vertical = 0L
    private var travel = 0L
    private var horizontal = 0L
    private var parentOffset: Int? = null
    private var wrapDistance = 0L
    private var multipleItems = false
    private val seen = mutableSetOf<ScrollSample>()
    private var pixelBaseline: ScrollSample? = null
    private var pagerBaseline: ScrollSample? = null
    private var sawPager = false
    private val pixelEvents = LinkedHashSet<ScrollSample>()

    fun reset() {
        mirroredListAt = null
        baseline = null
        pixelBaseline = null
        pixelEvents.clear()
        seen.clear()
        clearMotion()
    }

    fun acceptPixels(sample: ScrollSample, viewport: Int): Measurement? {
        if (viewport <= 0 || sample.time <= 0 || sample.container.isBlank()) return null
        if (sample.time < (pixelBaseline?.time ?: 0) || !pixelEvents.add(sample)) return null
        if (pixelEvents.size > 64) pixelEvents.remove(pixelEvents.first())
        val prior = pixelBaseline?.takeIf {
            it.window == sample.window && it.container == sample.container && sample.time - it.time <= 2_000
        }
        pixelBaseline = sample
        val comparable = prior?.takeIf {
            it.maxY > 0 && it.maxY == sample.maxY && it.count == sample.count &&
                it.y in 0..it.maxY && sample.y in 0..sample.maxY
        }
        val dx = sample.dx?.takeUnless { it == -1 }?.toLong()
            ?: prior?.takeIf { it.x >= 0 && sample.x >= 0 }?.let { sample.x.toLong() - it.x } ?: 0
        val offset = comparable?.let { sample.y.toLong() - it.y }
        val reported = sample.dy?.takeUnless { it == -1 }?.toLong()
        val dy = reported ?: offset ?: return null
        if (dy == 0L || abs(dx) >= abs(dy) || offset == 0L) return null
        if (reported == null && (abs(dy) > viewport || (sample.y == 0 && abs(dy) > viewport / 4))) return null
        return abs(dy).takeIf { it <= viewport * 3L }?.let { Measurement(it, delta = dy) }
    }

    private fun clearMotion() {
        page = null
        source = null
        vertical = 0
        travel = 0
        horizontal = 0
        parentOffset = null
        wrapDistance = 0L
        multipleItems = false
        pagerBaseline = null
        sawPager = false
    }

    fun observe(sample: ScrollSample): Boolean {
        if (sample.time <= 0 || sample.container.isBlank()) return false
        if (sample in seen) return false
        if (seen.size >= 128) seen.remove(seen.first())
        seen.add(sample)
        val name = sample.container.substringAfterLast('.')
        // YouTube's parent layouts mirror the list and wrap their offsets mid-swipe.
        if (sample.youtube && source?.endsWith("RecyclerView") == true &&
            (name == "ViewGroup" || name == "FrameLayout") && sample.maxY == 0) {
            // A completed Short crosses the origin, then snaps back to zero.
            // Never add the parent delta to the child's travel.
            parentOffset = sample.y
            val delta = sample.dy ?: 0
            if (delta != -1 && delta.toLong() * vertical < 0) {
                wrapDistance = maxOf(wrapDistance, abs(delta.toLong()))
            }
            return true
        }
        sawPager = sawPager || sample.pager
        if (sample.from >= 0) multipleItems = sample.to > sample.from
        if (sample.pager && sample.from >= 0 && sample.from == sample.to &&
            (sample.count <= 0 || sample.from < sample.count)) {
            if (baseline == null) baseline = sample
            page = sample
        }
        if (sample.selected) return true
        val prior = pagerBaseline
        pagerBaseline = sample
        val offset = prior?.takeIf {
            it.window == sample.window && it.container == sample.container && it.maxY > 0 &&
                it.maxY == sample.maxY && sample.y in 0..sample.maxY && it.y in 0..it.maxY
        }?.let { sample.y.toLong() - it.y }
        val delta = sample.dy?.takeUnless { it == -1 }?.toLong() ?: offset ?: 0L
        val dx = sample.dx?.takeUnless { it == -1 }?.toLong() ?: 0L
        // Nested views can report the same motion. Keep one source per burst.
        if (source == null && (delta != 0L || dx != 0L)) source = sample.container
        if (sample.container == source) {
            if (offset != 0L) {
                vertical += delta
                if (abs(delta) > abs(dx)) travel += abs(delta)
            }
            horizontal += abs(dx)
        }
        return true
    }

    fun settle(height: Int): Measurement? {
        val start = baseline
        val end = page
        val dy = vertical
        val dx = horizontal
        val stream = source
        val incompleteShort = parentOffset != null && (wrapDistance < height / 3 || parentOffset != 0)
        val listInMotion = multipleItems
        val fullTravel = dx < abs(dy) && abs(dy) in (height * 85L / 100)..(height * 11L / 10)
        val distance = if (sawPager || parentOffset != null) abs(dy) else travel
        clearMotion()
        if (height <= 0) return null
        if (end != null && start != null) {
            if (start.window != end.window || start.container != end.container) {
                baseline = end
                return null
            }
            if (end.maxY > 0 && start.maxY > 0 && start.y >= 0 && end.y >= 0 &&
                start.from != end.from && abs(end.y.toLong() - start.y) < height * 0.75) return null
            baseline = end
            if (abs(start.from - end.from) != 1 || (dx != 0L && dx >= abs(dy)) || incompleteShort) return null
            return Measurement(height.toLong(), start.from to end.from)
        }
        if (incompleteShort || (start != null && stream == start.container)) return null
        // A mirrored Shorts stream must return to its origin. Without an index,
        // credit its measured pixel travel instead of assuming a screen height.
        if (listInMotion || distance <= dx || distance > height * 3L) return null
        if (parentOffset != null && !fullTravel) return null
        return Measurement(distance, delta = dy.takeIf { it != 0L })
    }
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
