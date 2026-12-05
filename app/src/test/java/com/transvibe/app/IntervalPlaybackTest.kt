package com.transvibe.app

import com.transvibe.app.processing.*
import org.junit.Assert.*
import org.junit.Test

class IntervalPlaybackTest {
    private val prefix = ProgressivePlayback("j").advance(10_000_000L, true)
    private val coverage = SubtitleIntervalCoverage.fromPrefix(10_000_000L)
        .add(MediaTimeRange(70_000_000L, 90_000_000L))
    private val published = prefix.withVerifiedCoverage(coverage, true)

    @Test fun independentRangeDoesNotAuthorizeTheGap() {
        assertEquals(10_000_000L, published.readyThroughUs)
        assertTrue(published.canPlay(75_000L))
        assertFalse(published.canPlay(50_000L))
        assertFalse(published.canPlay(69_999L))
        assertFalse(published.canPlay(89_750L))
        assertEquals(15_000L, ProgressiveSeekPolicy.aheadMs(published, 75_000L))
        assertEquals(0L, ProgressiveSeekPolicy.aheadMs(published, 50_000L))
    }

    @Test fun pageAndContextNeverReadAcrossGap() {
        val page = LiveSubtitleRange.forCoverage(75_000L, published)!!
        assertEquals(70_000_000L, page.startUs)
        assertEquals(90_000_000L, page.endUs)
        assertEquals(70_000_000L, page.readStartUs)
        assertEquals(90_000_000L, page.readEndUs)
        assertNull(LiveSubtitleRange.forCoverage(50_000L, published))
        val loaded = published.copy(readyThroughUs = page.endUs, verifiedIntervals = emptyList())
        assertTrue(ProgressiveSeekPolicy.canUsePage(published, loaded, page, 75_000L))
        assertFalse(ProgressiveSeekPolicy.canUsePage(published, loaded, page, 50_000L))
        assertFalse(ProgressiveSeekPolicy.canUsePage(prefix, loaded, page, 75_000L))
    }

    @Test fun oldPageContextCannotAuthorizeAfterCoverageShrinks() {
        val page = LiveSubtitleRange.forCoverage(75_000L, published)!!
        val loaded = published.copy(readyThroughUs = page.endUs, verifiedIntervals = emptyList())
        val reduced = prefix.withVerifiedCoverage(SubtitleIntervalCoverage.fromPrefix(10_000_000L)
            .add(MediaTimeRange(70_000_000L, 80_000_000L)), true)
        assertTrue(reduced.canPlay(75_000L))
        assertFalse(ProgressiveSeekPolicy.canUsePage(reduced, loaded, page, 75_000L))
    }

    @Test fun gapFillJoinsIntervalsAndAllowsContinuousPlayback() {
        val joined = published.withVerifiedCoverage(coverage.add(MediaTimeRange(10_000_000L, 70_000_000L)), false)
        assertEquals(90_000_000L, joined.readyThroughUs)
        assertTrue(joined.verifiedIntervals.isEmpty())
        assertTrue(joined.canPlay(50_000L))
        assertEquals(40_000L, ProgressiveSeekPolicy.aheadMs(joined, 50_000L))
    }

    @Test fun stoppedRangesRemainReadableAndCompletedStateDoesNotAuthorizeBeyondEnd() {
        val stopped = published.stop()
        assertTrue(ProgressiveSeekPolicy.cannotReach(stopped, 50_000L))
        assertFalse(ProgressiveSeekPolicy.cannotReach(stopped, 75_000L))
        assertEquals(stopped, stopped.withVerifiedCoverage(coverage, true))
        val done = published.finish(100_000_000L)
        assertTrue(done.verifiedIntervals.isEmpty())
        assertTrue(done.canPlay(99_999L))
        assertTrue(done.canPlay(100_000L))
        assertFalse(done.canPlay(100_001L))
        assertFalse(done.canPlay(-1L))
    }
}
