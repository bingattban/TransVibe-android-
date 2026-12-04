package com.transvibe.app

import com.transvibe.app.processing.PlaybackDemand
import com.transvibe.app.processing.PlaybackDemandPolicy
import com.transvibe.app.processing.ProgressivePlayback
import org.junit.Assert.*
import org.junit.Test

class PlaybackDemandPolicyTest {
    private val max = 320000
    private val coverage = ProgressivePlayback("job").advance(100_000_000L, true)

    @Test fun viewerNearFrontierUsesShortWindow() {
        assertEquals(128000, PlaybackDemandPolicy.windowSamples(max, coverage, PlaybackDemand("job", 105_000)))
        assertEquals(128000, PlaybackDemandPolicy.windowSamples(max, coverage, PlaybackDemand("job", 70_000)))
    }

    @Test fun farSeekUsesNormalSequentialWindowsUntilNear() {
        val demand = PlaybackDemand("job", 180_000)
        assertEquals(max, PlaybackDemandPolicy.windowSamples(max, coverage, demand))
        assertEquals(128000, PlaybackDemandPolicy.windowSamples(max, coverage.advance(155_000_000L, true), demand))
    }

    @Test fun wrongJobPausedAndStoppedDemandDoNotChangeWindows() {
        assertEquals(max, PlaybackDemandPolicy.windowSamples(max, coverage, PlaybackDemand("other", 100_000)))
        assertEquals(max, PlaybackDemandPolicy.windowSamples(max, coverage, null))
        assertEquals(max, PlaybackDemandPolicy.windowSamples(max, coverage.stop(), PlaybackDemand("job", 100_000)))
        assertEquals(max, PlaybackDemandPolicy.windowSamples(max, coverage.finish(100_000_000L), PlaybackDemand("job", 100_000)))
    }

    @Test fun doesNotExpandExistingLimitsOrAssumeFirstCue() {
        assertEquals(64_000, PlaybackDemandPolicy.windowSamples(64_000, coverage, PlaybackDemand("job", 100_000)))
        assertEquals(max, PlaybackDemandPolicy.windowSamples(max, ProgressivePlayback("job"), PlaybackDemand("job", 0)))
        assertEquals(0L, PlaybackDemandPolicy.bucket(-1))
        assertEquals(4_000L, PlaybackDemandPolicy.bucket(5_999))
    }
}
