package com.transvibe.app

import com.transvibe.app.processing.LiveSubtitleRange
import org.junit.Assert.*
import org.junit.Test

class LiveSubtitleRangeTest {
    @Test fun rangeNeverExposesUnpublishedAudio() {
        val range = LiveSubtitleRange.forPosition(0L, 8_000_000L)!!
        assertEquals(0L, range.startUs)
        assertEquals(8_000_000L, range.endUs)
        assertEquals(8_000_000L, range.readEndUs)
        assertFalse(range.contains(9000L))
    }

    @Test fun fullPageDoesNotChangeWithDistantProgress() {
        val first = LiveSubtitleRange.forPosition(120_000L, 500_000_000L)!!
        val later = LiveSubtitleRange.forPosition(150_000L, 900_000_000L)!!
        assertEquals(first, later)
        assertEquals(120_000_000L, first.startUs)
        assertEquals(240_000_000L, first.endUs)
        assertEquals(90_000_000L, first.readStartUs)
        assertEquals(270_000_000L, first.readEndUs)
    }

    @Test fun futureAndEndPositionsRemainInsidePublishedRange() {
        assertNull(LiveSubtitleRange.forPosition(0, 0))
        val range = LiveSubtitleRange.forPosition(900_000L, 120_000_000L)!!
        assertEquals(60_000_000L, range.startUs)
        assertTrue(range.contains(120_000L))
        assertFalse(range.contains(900_000L))
    }

    @Test fun adjacentPagesOverlapForPrefetch() {
        val first = LiveSubtitleRange.forPosition(0, 500_000_000)!!
        val next = LiveSubtitleRange.forPosition(60_000, 500_000_000)!!
        assertTrue(first.contains(60_000))
        assertTrue(next.contains(110_000))
        assertFalse(next.contains(0))
    }
}
