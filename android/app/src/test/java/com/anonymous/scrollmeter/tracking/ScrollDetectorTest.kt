package com.anonymous.scrollmeter.tracking

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScrollDetectorTest {
    private val detector = ScrollDetector()
    private val viewport = 2_000

    private fun scroll(time: Long, dy: Int? = null, y: Int = -1, max: Int = -1) =
        ScrollSample(7, "RecyclerView", time, 0, dy, -1, y, max, -1, -1, -1)

    private fun page(time: Long, from: Int, to: Int = from, y: Int = -1) =
        ScrollSample(7, "VerticalViewPager", time, 0, null, -1, y,
            if (y >= 0) 20_000 else -1, from, to, 12, pager = true)

    @Test fun convertsReportedPixelsAndFullViewport() {
        assertEquals(25_400L, toMicrometres(400, viewport, 400f, null))
        assertEquals(148_000L, toMicrometres(viewport.toLong(), viewport, 400f, 14.8))
        assertNull(toMicrometres(400, viewport, Float.NaN, null))
        assertNull(toMicrometres(400, viewport, 0f, null))
    }

    @Test fun countsBothDirectionsAndKeepsRapidLegitimateEvents() {
        val first = scroll(100, 32)
        assertEquals(Measurement(32, delta = 32), detector.accept(first, viewport))
        assertEquals(Measurement(32, delta = -32), detector.accept(scroll(101, -32), viewport))
        assertEquals(Measurement(32, delta = 32), detector.accept(scroll(102, 32), viewport))
        assertNull(detector.accept(first, viewport))
        assertNull(detector.accept(scroll(102, 32), viewport))
    }

    @Test fun excludesHorizontalMovement() {
        assertNull(detector.accept(scroll(100, 8).copy(dx = 45), viewport))
        assertNull(detector.accept(scroll(110, 0).copy(dx = -45), viewport))
    }

    @Test fun offsetFallbackRequiresStableNumericContext() {
        assertNull(detector.accept(scroll(100, y = 100, max = 8_000), viewport))
        assertEquals(Measurement(40, delta = 40), detector.accept(scroll(110, y = 140, max = 8_000), viewport))
        assertEquals(Measurement(20, delta = -20), detector.accept(scroll(120, y = 120, max = 8_000), viewport))
        assertNull(detector.accept(scroll(130, y = 120, max = 8_000), viewport))
        assertNull(detector.accept(scroll(140, y = 9_000, max = 8_000), viewport))
        assertNull(detector.accept(scroll(150, y = 200, max = 8_000), viewport))
        assertNull(detector.accept(scroll(160, y = 900, max = 9_000), viewport))
        assertNull(detector.accept(scroll(170, y = 950, max = 9_000).copy(container = "OtherList"), viewport))
    }

    @Test fun pagesCountOnceInEitherDirectionAfterLongViewingPause() {
        assertNull(detector.accept(page(100, 0, y = 0), viewport))
        assertNull(detector.accept(page(40_000, 0, 1, y = 500), viewport))
        assertNull(detector.accept(page(40_050, 1, y = 500), viewport))
        assertEquals(Measurement(2_000, 0 to 1), detector.accept(page(40_100, 1, y = 2_000), viewport))
        assertNull(detector.accept(page(40_200, 1, y = 2_000), viewport))
        assertEquals(Measurement(2_000, 1 to 0), detector.accept(page(41_000, 0, y = 0), viewport))
    }

    @Test fun cancelledPageGestureDoesNotAddDistance() {
        assertNull(detector.accept(page(100, 0, y = 0), viewport))
        assertNull(detector.accept(page(120, 0, 1, y = 900).copy(dy = 900), viewport))
        assertNull(detector.accept(page(140, 0, y = 0), viewport))
    }

    @Test fun missingPageIndicesUsePixelFallbackWithoutDoubleCounting() {
        assertEquals(Measurement(70, delta = 70), detector.accept(page(100, -1).copy(dy = 70), viewport))
        assertNull(detector.accept(page(120, 1), viewport))
        assertNull(detector.accept(page(140, 1, 2).copy(dy = 70), viewport))
        assertEquals(Measurement(2_000, 1 to 2), detector.accept(page(160, 2), viewport))
    }

    @Test fun switchingAndPausingRequireAFreshBaseline() {
        val instagram = "com.instagram.android"
        val youtube = "com.google.android.youtube"
        assertTrue(canMeasure(true, false, instagram, 7, instagram, 7))
        assertFalse(canMeasure(true, false, youtube, 7, instagram, 7))
        assertFalse(canMeasure(true, false, instagram, 8, instagram, 7))
        assertFalse(canMeasure(true, true, instagram, 7, instagram, 7))
        assertFalse(canMeasure(false, false, instagram, 7, instagram, 7))
        detector.accept(scroll(100, y = 1_000, max = 8_000), viewport)
        detector.reset()
        assertNull(detector.accept(scroll(110, y = 200, max = 8_000), viewport))
        assertTrue(canMeasure(true, false, instagram, 7, instagram, 7))
        assertEquals(Measurement(25, delta = 25), detector.accept(scroll(120, y = 225, max = 8_000), viewport))
    }

    @Test fun shortsMirroredParentDeltasDoNotInflateListTravel() {
        var time = 100L
        fun frame(delta: Int, mirrored: Int = delta): Long {
            val list = scroll(time, delta, 0, 0).copy(youtube = true)
            val pixels = detector.accept(list, viewport)?.pixels ?: 0L
            for (parent in listOf("android.view.ViewGroup", "android.widget.FrameLayout")) {
                assertNull(detector.accept(list.copy(container = parent, dy = mirrored, time = time + 10), viewport))
            }
            time += 120
            return pixels
        }
        assertEquals(2068L, frame(398) + frame(411) + frame(353, -1715) + frame(906))
        assertEquals(2068L, frame(-398) + frame(-411) + frame(-353, 1715) + frame(-906))
        detector.reset()
        val standalone = scroll(time, 50).copy(container = "FrameLayout", youtube = true)
        assertEquals(50L, detector.accept(standalone, viewport)?.pixels)
    }

    @Test fun shortsAcceptChangingCountsAndIgnoreRepeatedSelections() {
        val id = "com.google.android.youtube"
        assertTrue(isShortsPager(id, "youtube.ReelWatchActivity", "ViewPager", -1))
        assertFalse(isShortsPager(id, "HomeActivity", "ViewPager", -1))
        assertFalse(isShortsPager(id, "ReelWatchActivity", "ViewPager", 500))
        fun short(time: Long, index: Int, count: Int) =
            page(time, index).copy(shorts = true, count = count)
        assertNull(detector.accept(short(100, 0, -1), viewport))
        assertEquals(Measurement(2000, 0 to 1), detector.accept(short(200, 1, 3), viewport))
        assertNull(detector.accept(short(210, 1, 6), viewport))
        assertEquals(Measurement(2000, 1 to 0), detector.accept(short(300, 0, 8), viewport))
    }

    @Test fun pagerDetectionRequiresKnownVerticalEvidence() {
        assertTrue(isPager("com.instagram.android", "ClipsViewPager", -1, 0))
        assertTrue(isPager("com.google.android.youtube", "ShortsViewPager", -1, -1))
        assertTrue(isPager("com.zhiliaoapp.musically", "VerticalViewPager", 0, -1))
        assertTrue(isPager("com.ss.android.ugc.trill", "VerticalViewPager", 0, -1))
        assertTrue(isPager("com.facebook.katana", "ReelsPager", 0, -1))
        assertFalse(isPager("com.instagram.android", "ViewPager", 6000, 0))
        assertFalse(isPager("com.instagram.android", "ViewPager2", -1, -1))
        assertFalse(isPager("com.google.android.youtube", "RecyclerView", 0, 6000))
        assertFalse(isPager("unknown", "VerticalViewPager", 0, -1))
    }
}
