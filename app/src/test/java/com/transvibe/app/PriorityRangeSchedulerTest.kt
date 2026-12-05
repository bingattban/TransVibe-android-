package com.transvibe.app

import com.transvibe.app.processing.MediaTimeRange
import com.transvibe.app.processing.SubtitleIntervalCoverage
import com.transvibe.app.processing.PriorityRangeScheduler
import com.transvibe.app.processing.RangeWorkKind
import com.transvibe.app.processing.PlaybackDemand
import com.transvibe.app.processing.ProgressivePlayback
import org.junit.Assert.*
import org.junit.Test

class PriorityRangeSchedulerTest {
    private val duration = 180_000_000L

    @Test fun distantCoverageNeverClaimsAnUntranslatedGap() {
        val c = SubtitleIntervalCoverage.fromPrefix(20_000_000)
            .add(MediaTimeRange(100_000_000, 120_000_000))
        assertEquals(20_000_000L, c.contiguousThroughUs)
        assertEquals(listOf(MediaTimeRange(20_000_000, 100_000_000),
            MediaTimeRange(120_000_000, duration)), c.missingWithin(duration))
        assertFalse(c.isComplete(duration))
    }

    @Test fun adjacencyAndOverlapMergeOnlyWhenGapIsFilled() {
        val c = SubtitleIntervalCoverage.empty().add(MediaTimeRange(40, 80))
            .add(MediaTimeRange(0, 20)).add(MediaTimeRange(15, 40))
        assertEquals(listOf(MediaTimeRange(0, 80)), c.ranges)
        assertTrue(c.isComplete(80))
        assertEquals(80L, c.contiguousThroughUs)
        assertFalse(c.isComplete(81))
    }

    @Test fun priorityIncludesRequestedPositionAndStaysWithinGap() {
        val c = SubtitleIntervalCoverage.fromPrefix(20_000_000)
            .add(MediaTimeRange(110_000_000, 130_000_000))
        val w = PriorityRangeScheduler.next(duration, c, 105_000, true)!!
        assertEquals(RangeWorkKind.PRIORITY, w.kind)
        assertTrue(w.range.contains(105_000_000))
        assertEquals(MediaTimeRange(103_000_000, 110_000_000), w.range)
        assertEquals(20_000_000L, c.contiguousThroughUs)
    }

    @Test fun afterPriorityEarliestGapGetsATurnAndCompletedWorkIsNotRepeated() {
        val c = SubtitleIntervalCoverage.fromPrefix(20_000_000)
        val priority = PriorityRangeScheduler.next(duration, c, 100_000, true)!!
        val updated = c.add(priority.range)
        val gap = PriorityRangeScheduler.next(duration, updated, 100_000, false)!!
        assertEquals(RangeWorkKind.FILL_GAP, gap.kind)
        assertEquals(MediaTimeRange(20_000_000, 40_000_000), gap.range)
        val sameDemand = PriorityRangeScheduler.next(duration, updated, 100_000, true)!!
        assertEquals(gap, sameDemand)
    }

    @Test fun endOfFileAndOverflowStayBounded() {
        val w = PriorityRangeScheduler.next(duration, SubtitleIntervalCoverage.empty(), Long.MAX_VALUE, true)!!
        assertEquals(duration, w.range.endUs)
        assertTrue(w.range.endUs - w.range.startUs <= PriorityRangeScheduler.MAX_RANGE_US)
        assertNull(PriorityRangeScheduler.next(0L, SubtitleIntervalCoverage.empty(), 0L, true))
        assertNull(PriorityRangeScheduler.next(duration, SubtitleIntervalCoverage.fromPrefix(duration), 0L, true))
    }

    @Test fun previewRequiresActiveMatchingJobAndFarAheadDemand() {
        val published = ProgressivePlayback("j").advance(20_000_000, true)
        assertNotNull(PriorityRangeScheduler.previewPriority(duration, published, PlaybackDemand("j", 90_000)))
        assertNull(PriorityRangeScheduler.previewPriority(duration, published, PlaybackDemand("other", 90_000)))
        assertNull(PriorityRangeScheduler.previewPriority(duration, published, PlaybackDemand("j", 40_000)))
        assertNull(PriorityRangeScheduler.previewPriority(duration, published.stop(), PlaybackDemand("j", 90_000)))
        assertNull(PriorityRangeScheduler.previewPriority(duration, published, null))
    }

    @Test fun fillingAllGapsCompletesCoverageWithoutChangingOriginal() {
        val original = SubtitleIntervalCoverage.fromPrefix(20_000_000)
        var coverage = original.add(MediaTimeRange(100_000_000, 120_000_000))
        repeat(8) {
            val next = PriorityRangeScheduler.next(duration, coverage, null, false)
            if (next != null) coverage = coverage.add(next.range)
        }
        assertTrue(coverage.isComplete(duration))
        assertEquals(duration, coverage.contiguousThroughUs)
        assertEquals(20_000_000L, original.contiguousThroughUs)
    }
}
