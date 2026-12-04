package com.transvibe.app

import com.transvibe.app.diagnostics.ProcessingPerformance
import com.transvibe.app.diagnostics.PerformanceOutcome
import com.transvibe.app.processing.ProgressivePlayback
import com.transvibe.app.processing.ProgressiveWindowItem
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class ProgressiveStartupTest {
    @Test fun introSilenceKeepsStartupWindowShort() {
        val max = 320000
        var state = ProgressivePlayback("job")
        repeat(3) { index ->
            assertEquals(128000, ProgressivePlayback.windowSamples(true, state.hasCues, max))
            state = state.advance((index + 1) * 8_000_000L, false)
        }
        assertFalse(state.canPlay(0L))
        state = state.advance(32_000_000L, true)
        assertTrue(state.canPlay(0L))
        assertEquals(max, ProgressivePlayback.windowSamples(true, state.hasCues, max))
    }

    @Test fun resumeAndSmallCapacityKeepExistingBounds() {
        assertEquals(320000, ProgressivePlayback.windowSamples(false, false, 320000))
        assertEquals(64000, ProgressivePlayback.windowSamples(true, false, 64000))
    }

    @Test fun silenceBarrierHasNoPcmAndAdvancesExistingPlayablePrefix() = runTest {
        val channel = Channel<ProgressiveWindowItem>(1, onUndeliveredElement = { it.close() })
        channel.send(ProgressiveWindowItem.WindowEnd(20_000_000L))
        val barrier = channel.receive() as ProgressiveWindowItem.WindowEnd
        val state = ProgressivePlayback("job").advance(8_000_000L, true).advance(barrier.endUs, false)
        assertTrue(state.canPlay(19000L))
        assertEquals(20_000_000L, state.readyThroughUs)
        barrier.close()
        channel.cancel()
    }

    @Test fun firstPlayableMeasurementIsMonotonicAndRecordedOnlyOnce() {
        var now = 100L
        val telemetry = ProcessingPerformance({ now }, { null }, { null })
        assertTrue(telemetry.summary(PerformanceOutcome.FAILED).contains("firstPlayableMs=NA"))
        now = 12100L
        telemetry.recordFirstPlayable()
        now = 24000L
        telemetry.recordFirstPlayable()
        assertTrue(telemetry.summary(PerformanceOutcome.COMPLETED).contains("firstPlayableMs=12000"))
    }
}
