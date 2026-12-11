package com.scrollmeter.app.tracking

import kotlin.math.abs
import kotlin.math.roundToLong

data class SupportedApp(val packageId: String, val title: String, val pagerNames: Set<String>)

object SupportedApps {
    val all = listOf(
        SupportedApp("com.instagram.android", "Instagram", setOf("reelspager", "reelsviewpager", "clipsviewpager", "verticalviewpager")),
        SupportedApp("com.google.android.youtube", "YouTube", setOf("shortspager", "shortsviewpager", "reelviewpager", "verticalviewpager")),
        SupportedApp("com.zhiliaoapp.musically", "TikTok", setOf("verticalviewpager", "verticalpager")),
        SupportedApp("com.ss.android.ugc.trill", "TikTok", setOf("verticalviewpager", "verticalpager")),
        SupportedApp("com.facebook.katana", "Facebook", setOf("reelspager", "reelsviewpager", "verticalviewpager"))
    )
    val byPackage = all.associateBy { it.packageId }
    fun title(packageId: String) = byPackage[packageId]?.title ?: packageId
}

data class ScrollSample(
    val packageId: String,
    val windowId: Int,
    val sourceClass: String,
    val time: Long,
    val dx: Int?,
    val dy: Int?,
    val x: Int,
    val y: Int,
    val maxY: Int,
    val from: Int,
    val to: Int,
    val count: Int
) {
    val hasOffset get() = maxY > 0 && y in 0..maxY
    val singlePage get() = from >= 0 && from == to && to < count && count > 1
}

data class ScreenMeasurement(val viewportPx: Int, val verticalDpi: Double, val calibrationCm: Double?) {
    val micrometresPerPixel: Double
        get() {
            if (viewportPx <= 0) return 0.0
            if (calibrationCm != null && calibrationCm.isFinite() && calibrationCm in 3.0..100.0) {
                return calibrationCm * 10_000 / viewportPx
            }
            return if (verticalDpi in 40.0..1_500.0) 25_400 / verticalDpi else 0.0
        }

    fun distance(pixels: Long): Long = (abs(pixels.toDouble()) * micrometresPerPixel).roundToLong()
    val viewportMicrometres get() = distance(viewportPx.toLong())
}

data class Measurement(
    val micrometres: Long,
    val delta: Long? = null,
    val transition: Pair<Int, Int>? = null
)

class ScrollEngine {
    private var foreground: Pair<String, Int>? = null
    private var previous: ScrollSample? = null
    private var settledPage: ScrollSample? = null
    private val recent = LinkedHashSet<ScrollSample>()
    private var lastTime = 0L

    fun setForeground(packageId: String?, windowId: Int) {
        val next = packageId?.let { it to windowId }
        if (next == foreground) return
        foreground = next
        previous = null
        settledPage = null
        recent.clear()
        lastTime = 0L
    }

    fun measure(sample: ScrollSample, screen: ScreenMeasurement): Measurement? {
        if (foreground != (sample.packageId to sample.windowId)) return null
        val app = SupportedApps.byPackage[sample.packageId] ?: return null
        if (sample.time <= 0 || sample.time < lastTime || !recent.add(sample)) return null
        lastTime = sample.time
        if (recent.size > 32) recent.remove(recent.first())

        val prior = previous?.takeIf { it.sourceClass == sample.sourceClass && sample.sourceClass.isNotBlank() }
        previous = sample
        if (prior == null) settledPage = null
        val offset = prior?.takeIf {
            it.hasOffset && sample.hasOffset && it.maxY == sample.maxY && it.count == sample.count
        }
        val dx = sample.dx?.toLong() ?: prior?.takeIf { it.x >= 0 && sample.x >= 0 }
            ?.let { sample.x.toLong() - it.x } ?: 0L
        val shift = offset?.let { sample.y.toLong() - it.y }
        val dy = sample.dy?.toLong()?.takeIf { it != 0L } ?: shift ?: 0L
        if (dx != 0L && abs(dx) >= abs(dy)) {
            settledPage = null
            return null
        }

        val name = sample.sourceClass.substringAfterLast('.').lowercase()
        if (name in app.pagerNames) {
            // Only supported vertical pager classes use page indices. RecyclerView ranges
            // and generic ViewPager classes can represent feeds or horizontal carousels.
            if (sample.singlePage) {
                val old = settledPage
                settledPage = sample
                if (old != null && old.count == sample.count && old.from != sample.from) {
                    val travelled = abs(sample.from.toLong() - old.from)
                    val pixels = screen.viewportPx.toLong() * travelled
                    val agrees = !sample.hasOffset || !old.hasOffset ||
                        (sample.maxY == old.maxY &&
                            abs(abs(sample.y.toLong() - old.y) - pixels) <= screen.viewportPx / 5)
                    if (agrees && travelled == 1L) {
                        return screen.distance(pixels).takeIf { it > 0 }?.let {
                            Measurement(it, transition = old.from to sample.from)
                        }
                    }
                    return null
                }
                return null
            }
            // Suppress intermediate pixels once this stream has supplied page metadata.
            if (settledPage != null || sample.from in 0 until sample.count) return null
        }

        if (dy == 0L || abs(dy) > screen.viewportPx.toLong()) return null
        if (shift == 0L && sample.dy == prior?.dy) return null
        if (sample.dy == null) {
            if (offset == null || sample.sourceClass.isBlank()) return null
            if (sample.y == 0 && offset.y > 0 && sample.from >= 0 &&
                offset.from >= 0 && sample.from != offset.from && abs(dy) > screen.viewportPx / 4) return null
        }
        return screen.distance(dy).takeIf { it > 0 }?.let { Measurement(it, delta = dy) }
    }
}
