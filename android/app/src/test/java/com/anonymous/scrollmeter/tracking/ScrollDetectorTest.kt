package com.anonymous.scrollmeter.tracking

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScrollDetectorTest {
    private val detector = ScrollDetector()
    private val viewport = 2_000

    private fun scroll(time: Long, dy: Int) =
        ScrollSample(7, "RecyclerView", time, 0, dy, 0, 0, 0, -1, -1, -1)

    private fun page(time: Long, index: Int) =
        ScrollSample(7, "VerticalViewPager", time, 0, null, 0, -1, -1, index, index, 12, pager = true)

    @Test fun shortsParentsMustFollowTheListWithinTheSettleWindow() {
        val list = scroll(100, 500).copy(youtube = true)
        val parent = list.copy(container = "android.widget.FrameLayout", time = 380)
        assertEquals(ScrollRoute.Ignore, detector.route(parent, false))
        assertEquals(ScrollRoute.Swipe, detector.route(list, false))
        assertEquals(ScrollRoute.Swipe, detector.route(parent, true))
        assertEquals(ScrollRoute.Ignore, detector.route(parent.copy(time = 381), false))
        assertEquals(ScrollRoute.Ignore, detector.route(parent.copy(time = 99), true))
        detector.reset()
        assertEquals(ScrollRoute.Ignore, detector.route(parent, false))
    }

    @Test fun pendingSwipeSuppressesUnrelatedPixelEvents() {
        val feed = scroll(100, 50)
        assertEquals(ScrollRoute.Pixels, detector.route(feed, false))
        assertEquals(ScrollRoute.Ignore, detector.route(feed, true))
        assertEquals(ScrollRoute.Swipe, detector.route(page(101, 1), true))
        assertEquals(ScrollRoute.Pixels, detector.route(feed.copy(youtube = true, count = 10), false))
    }

    @Test fun convertsReportedPixelsAndFullViewport() {
        assertEquals(25_400L, toMicrometres(400, viewport, 400f, null))
        assertEquals(148_000L, toMicrometres(viewport.toLong(), viewport, 400f, 14.8))
        assertNull(toMicrometres(400, viewport, Float.NaN, null))
        assertNull(toMicrometres(400, viewport, 0f, null))
    }

    private fun swipe(vararg deltas: Int): Measurement? {
        deltas.forEachIndexed { i, delta -> detector.observe(scroll(100L + i, delta).copy(pager = true)) }
        return detector.settle(viewport)
    }

    @Test fun feedMeasuresShortRapidMovementsInBothDirections() {
        assertEquals(100L, detector.acceptPixels(scroll(100, 100), viewport)?.pixels)
        assertEquals(80L, detector.acceptPixels(scroll(101, 80), viewport)?.pixels)
        assertEquals(50L, detector.acceptPixels(scroll(102, -50), viewport)?.pixels)
        assertNull(detector.acceptPixels(scroll(103, 50).copy(dx = 100), viewport))
    }

    @Test fun cancelledDragAndBounceNetToZero() {
        assertNull(swipe(1100, 820, -1000, -920))
        assertNull(swipe(-850, 850))
    }

    @Test fun unindexedFallbackCreditsReportedPixels() {
        assertEquals(1810L, swipe(400, 500, 910)?.pixels)
        assertEquals(2100L, swipe(-1050, -1050)?.pixels)
        assertNull(detector.settle(viewport))
    }

    @Test fun listIndexChangeAloneIsNotACompletedSwipe() {
        assertNull(detector.acceptPixels(scroll(100, 0).copy(from = 1, to = 1, count = 20), viewport))
        val measurement = detector.acceptPixels(scroll(200, 15).copy(from = 2, to = 2, count = 20), viewport)
        assertEquals(Measurement(15, delta = 15), measurement)
    }

    @Test fun ordinaryListFlingUsesReportedTravel() {
        val measurement = detector.acceptPixels(scroll(100, 1700).copy(from = 3, to = 8, count = 20), viewport)
        assertEquals(Measurement(1700, delta = 1700), measurement)
    }

    @Test fun offsetFallbackRequiresTheSameContextAndRejectsJumpsAndResets() {
        val sample = scroll(100, -1).copy(y = 800, maxY = 6000)
        assertNull(detector.acceptPixels(sample, viewport))
        assertEquals(120L, detector.acceptPixels(sample.copy(time = 200, y = 920), viewport)?.pixels)
        assertNull(detector.acceptPixels(sample.copy(time = 300, y = 0), viewport))
        assertNull(detector.acceptPixels(sample.copy(time = 400, y = 3000), viewport))
        assertNull(detector.acceptPixels(sample.copy(time = 500, y = 3100, window = 8), viewport))
        assertNull(detector.acceptPixels(sample.copy(time = 600, y = 3200, window = 8, container = "ListView"), viewport))
    }

    @Test fun fixedOffsetsDoNotSuppressExplicitTravel() {
        val first = scroll(100, 120).copy(maxY = 9000)
        assertEquals(120L, detector.acceptPixels(first, viewport)?.pixels)
        assertEquals(90L, detector.acceptPixels(first.copy(time = 120, dy = -90), viewport)?.pixels)
    }

    @Test fun infiniteFeedsCanReportOffsetsWithoutDeltasOrStableMaximum() {
        val first = scroll(100, 0).copy(y = 120, maxY = -1)
        assertNull(detector.acceptPixels(first, viewport))
        assertEquals(80L, detector.acceptPixels(first.copy(time = 120, y = 200), viewport)?.pixels)
        assertEquals(60L, detector.acceptPixels(first.copy(time = 140, y = 260, maxY = 4000), viewport)?.pixels)
    }

    @Test fun listOnlyEventsEstimateTravelOnceAndIgnoreHorizontalOrJumpingRanges() {
        val first = scroll(100, 0).copy(from = 1, to = 4, count = 50)
        val next = first.copy(time = 200, from = 2, to = 5)
        assertNull(detector.acceptPixels(first, viewport))
        assertEquals(500L, detector.acceptPixels(next, viewport)?.pixels)
        assertNull(detector.acceptPixels(next, viewport))
        assertEquals(32L, detector.acceptPixels(first.copy(time = 300, dy = -32), viewport)?.pixels)
        assertNull(detector.acceptPixels(next.copy(time = 400, from = 20, to = 23), viewport))
        assertNull(detector.acceptPixels(next.copy(time = 500, from = 21, to = 24, maxX = 600), viewport))
    }

    @Test fun duplicateEventsAreIgnored() {
        val sample = scroll(100, 950)
        assertEquals(950L, detector.acceptPixels(sample, viewport)?.pixels)
        assertNull(detector.acceptPixels(sample, viewport))
        assertTrue(detector.observe(sample))
        assertFalse(detector.observe(sample))
        assertEquals(950L, detector.settle(viewport)?.pixels)
    }

    @Test fun horizontalAndImplausibleMotionAreIgnored() {
        detector.observe(scroll(10, 1800).copy(dx = -2000))
        assertNull(detector.settle(viewport))
        assertNull(swipe(7000))
    }

    @Test fun indexedTransitionWinsOverPixelsAndHandlesMoreVideosLoading() {
        detector.observe(page(100, 0))
        detector.observe(scroll(110, 2000))
        detector.observe(page(200, 1).copy(count = 20))
        assertEquals(Measurement(2000, 0 to 1), detector.settle(viewport))
        detector.observe(page(300, 1))
        assertNull(detector.settle(viewport))
        detector.observe(page(400, 0))
        assertEquals(Measurement(2000, 1 to 0), detector.settle(viewport))
    }

    @Test fun temporaryPageChangesAndIndexJumpsDoNotCount() {
        detector.observe(page(100, 0))
        detector.observe(page(150, 1))
        detector.observe(page(200, 0))
        assertNull(detector.settle(viewport))
        detector.observe(page(250, 8))
        assertNull(detector.settle(viewport))
    }

    @Test fun switchingAndPausingRequireAFreshBaseline() {
        val instagram = "com.instagram.android"
        val youtube = "com.google.android.youtube"
        assertTrue(canMeasure(true, false, instagram, 7, instagram, 7))
        assertFalse(canMeasure(true, false, youtube, 7, instagram, 7))
        assertFalse(canMeasure(true, false, instagram, 8, instagram, 7))
        assertFalse(canMeasure(true, true, instagram, 7, instagram, 7))
        assertFalse(canMeasure(false, false, instagram, 7, instagram, 7))
        detector.observe(scroll(100, 1200))
        detector.reset()
        assertEquals(800L, swipe(800)?.pixels)
    }

    @Test fun recordedShortsSwipeCreditsReportedListPixelsWithoutCountingParents() {
        val deltas = listOf(398, 411, 353, 906)
        val offsets = listOf(398, 809, -906, 0)
        for (sign in listOf(1, -1)) {
            deltas.forEachIndexed { i, delta ->
                val list = scroll(100L + 100 * i, sign * delta).copy(youtube = true)
                detector.observe(list)
                for (parent in listOf("android.view.ViewGroup", "android.widget.FrameLayout")) {
                    detector.observe(list.copy(container = parent, y = sign * offsets[i],
                        dy = sign * (if (i == 2) -1715 else delta)))
                }
            }
            val result = requireNotNull(detector.settle(2150))
            assertEquals(2068L, result.pixels)
            assertNull(result.page)
            assertEquals(130665L, toMicrometres(result.pixels, 2150, 402f, null))
        }
    }

    @Test fun rapidShortsAreCountedAtEachSnapWithoutWaitingForIdle() {
        val results = mutableListOf<Long>()
        var time = 100L
        for (direction in listOf(1, 1, -1)) {
            val offsets = listOf(398, 809, -906, 0)
            listOf(398, 411, 353, 906).forEachIndexed { index, delta ->
                val list = scroll(time, direction * delta).copy(youtube = true)
                val parent = list.copy(time = time + 1, container = "ViewGroup",
                    y = direction * offsets[index], dy = direction * if (index == 2) -1715 else delta)
                for (event in listOf(list, parent, parent.copy(container = "FrameLayout"))) {
                    if (detector.route(event, true) == ScrollRoute.Swipe && detector.observe(event)) {
                        detector.takeCompletedShort(2150)?.let { results.add(it.pixels) }
                    }
                }
                time += 75
            }
        }
        assertEquals(listOf(2068L, 2068L, 2068L), results)
        assertNull(detector.settle(2150))
    }

    @Test fun missingListFrameUsesPageSpanOnlyAfterSnap() {
        val list = scroll(100, 353).copy(youtube = true)
        detector.observe(list)
        detector.observe(list.copy(container = "FrameLayout", y = -906, dy = -1715))
        assertNull(detector.takeCompletedShort(2150))
        detector.observe(list.copy(time = 200, dy = 906))
        detector.observe(list.copy(time = 201, container = "FrameLayout", y = 0, dy = 906))
        assertEquals(2068L, detector.takeCompletedShort(2150)?.pixels)
        assertNull(detector.settle(2150))
    }

    @Test fun missingFinalParentEventStillUsesFullListTravelAfterIdle() {
        val list = scroll(100, 1100).copy(youtube = true)
        detector.observe(list)
        detector.observe(list.copy(container = "ViewGroup", y = -900, dy = -900))
        detector.observe(list.copy(time = 200, dy = 900))
        assertEquals(2000L, detector.settle(viewport)?.pixels)
    }

    @Test fun staleParentZeroCannotFinishANewerDrag() {
        val first = scroll(100, 80).copy(youtube = true)
        detector.observe(first)
        detector.observe(first.copy(time = 101, container = "FrameLayout", y = 0))
        assertNull(detector.takeCompletedShort(viewport))
        detector.observe(first.copy(time = 190, dy = 1650))
        assertNull(detector.takeCompletedShort(viewport))
        detector.observe(first.copy(time = 250, dy = -1730))
        assertNull(detector.settle(viewport))
    }

    @Test fun cancelledShortDoesNotCountAsACompletedSnap() {
        val list = scroll(100, 900).copy(youtube = true)
        detector.observe(list)
        detector.observe(list.copy(container = "FrameLayout", y = 900))
        detector.observe(list.copy(time = 200, dy = -900))
        detector.observe(list.copy(time = 201, container = "FrameLayout", y = 0, dy = -900))
        assertNull(detector.takeCompletedShort(viewport))
        assertNull(detector.settle(viewport))
    }

    @Test fun indexedShortsCountIntermediatePagesButRejectUnobservedJumps() {
        for (index in 0..3) detector.observe(page(100L + index, index).copy(youtube = true))
        assertEquals(6000L, detector.settle(viewport)?.pixels)
        detector.observe(page(400, 7).copy(youtube = true))
        assertNull(detector.settle(viewport))
    }

    @Test fun unfinishedShortDoesNotCountEvenAfterLongDrag() {
        val list = scroll(100, 1900).copy(youtube = true)
        detector.observe(list)
        detector.observe(list.copy(container = "FrameLayout", y = 1900))
        assertNull(detector.settle(viewport))
    }

    @Test fun supportedPackagesAndShortsContextsAreExplicit() {
        assertEquals(listOf("Instagram", "YouTube", "Facebook", "Facebook Lite"), supportedApps.map { it.name })
        assertEquals(setOf("com.instagram.android", "com.google.android.youtube", "com.facebook.katana", "com.facebook.lite"), supportedPackages)
        assertTrue(isPager(FACEBOOK_LITE, "ReelsViewPager", 0, 1000))
        assertFalse(isPager(FACEBOOK_LITE, "ViewPager", 1000, 0))
        assertTrue(isPager(YOUTUBE, "ViewPager", -1, -1, "ReelWatchActivity"))
        assertFalse(isPager(YOUTUBE, "ViewPager", -1, -1, "HomeActivity"))
        assertTrue(isPager(YOUTUBE, "RecyclerView", 0, 0, "ShortsActivity"))
        assertFalse(isPager(YOUTUBE, "RecyclerView", 100, 0, "ShortsActivity"))
        assertFalse(isPager(FACEBOOK, "RecyclerView", 0, 0, "ShortsActivity"))
    }

    @Test fun pagerDetectionRequiresKnownVerticalEvidence() {
        assertTrue(isPager(FACEBOOK, "com.facebook.ReelsViewPager", -1, 0))
        assertTrue(isPager(FACEBOOK, "ViewPager2", 0, 1800))
        assertFalse(isPager(FACEBOOK, "ReelsViewPager", 1200, 0))
        assertFalse(isPager(FACEBOOK, "RecyclerView", 0, 6000))
        assertTrue(isPager("com.instagram.android", "ClipsViewPager", -1, 0))
        assertTrue(isPager("com.google.android.youtube", "ShortsViewPager", -1, -1))
        assertFalse(isPager("com.instagram.android", "ViewPager", 6000, 0))
        assertFalse(isPager("com.instagram.android", "ViewPager2", -1, -1))
        assertFalse(isPager("com.google.android.youtube", "RecyclerView", 0, 6000))
        assertTrue(isPager("unknown", "VerticalViewPager", 0, -1))
    }
}
