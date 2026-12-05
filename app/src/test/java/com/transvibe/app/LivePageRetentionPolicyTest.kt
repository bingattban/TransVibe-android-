package com.transvibe.app

import com.transvibe.app.processing.*
import org.junit.Assert.*
import org.junit.Test

class LivePageRetentionPolicyTest {
    private val published = ProgressivePlayback("job").advance(300_000_000L, true)
    private val page = LiveSubtitleRange.forCoverage(0L, published)!!
    private val loaded = published.copy(readyThroughUs = page.endUs)

    @Test fun keepsValidPageAcrossGridBoundary() {
        assertEquals(page, LivePageRetentionPolicy.select(60_000L, published, loaded, page))
        assertEquals(page, LivePageRetentionPolicy.select(114_000L, published, loaded, page))
    }

    @Test fun refreshesNearEndWhenForwardCoverageExists() {
        val next = LivePageRetentionPolicy.select(116_000L, published, loaded, page)!!
        assertTrue(next.endUs > page.endUs)
        assertTrue(next.contains(116_000L))
    }

    @Test fun neverRetainsForeignJobOrUnpublishedContext() {
        val changed = published.copy(jobId = "other")
        assertEquals(LiveSubtitleRange.forCoverage(60_000L, changed),
            LivePageRetentionPolicy.select(60_000L, changed, loaded, page))
        val reduced = ProgressivePlayback("job").advance(100_000_000L, true)
        val next = LivePageRetentionPolicy.select(60_000L, reduced, loaded, page)!!
        assertTrue(next.readEndUs <= reduced.readyThroughUs)
    }

    @Test fun distantGapDoesNotReuseCachedPage() {
        val independent = ProgressivePlayback("job").advance(10_000_000L, true)
            .withVerifiedCoverage(SubtitleIntervalCoverage.fromPrefix(10_000_000L)
                .add(MediaTimeRange(70_000_000L, 90_000_000L)), true)
        assertNull(LivePageRetentionPolicy.select(50_000L, independent, loaded, page))
        val next = LivePageRetentionPolicy.select(75_000L, independent, loaded, page)!!
        assertEquals(70_000_000L, next.readStartUs)
        assertEquals(90_000_000L, next.readEndUs)
    }

    @Test fun noReloadWhenReadyEndDoesNotAdvance() {
        val short = ProgressivePlayback("job").advance(90_000_000L, true)
        val shortPage = LiveSubtitleRange.forCoverage(0L, short)!!
        val shortLoaded = short.copy(readyThroughUs = shortPage.endUs)
        assertEquals(shortPage, LivePageRetentionPolicy.select(88_000L, short, shortLoaded, shortPage))
    }
}
