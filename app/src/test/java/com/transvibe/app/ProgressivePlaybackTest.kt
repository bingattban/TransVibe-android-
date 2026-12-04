package com.transvibe.app

import com.transvibe.app.processing.ProgressivePlayback
import org.junit.Assert.*
import org.junit.Test

class ProgressivePlaybackTest {
    @Test fun firstWindowIsEightSecondsAndPlaybackRequiresCues() {
        assertEquals(128000, ProgressivePlayback.FIRST_WINDOW_SAMPLES)
        val state = ProgressivePlayback("a")
        assertFalse(state.canPlay(0))
        assertFalse(state.advance(8_000_000L, false).canPlay(0))
        assertTrue(state.advance(8_000_000L, true).canPlay(0))
    }

    @Test fun onlyPersistedPrefixIsPlayableAndBoundaryHasSafetyMargin() {
        val ready = ProgressivePlayback("a").advance(8_000_000L, true)
        assertTrue(ready.canPlay(7749))
        assertFalse(ready.canPlay(7750))
        assertFalse(ready.canPlay(20000))
        val next = ready.advance(28_000_000L, true)
        assertTrue(next.canPlay(20000))
        assertEquals(28_000_000L, next.advance(10_000_000L, false).readyThroughUs)
    }

    @Test fun stoppedWorkDoesNotClaimUnprocessedAudio() {
        val stopped = ProgressivePlayback("a").advance(8_000_000L, true).stop()
        assertFalse(stopped.running)
        assertFalse(stopped.complete)
        assertFalse(stopped.canPlay(10000))
        assertEquals(stopped, stopped.advance(30_000_000L, true))
    }

    @Test fun successfulFinalPassMakesTrailingSilencePlayable() {
        val done = ProgressivePlayback("a").advance(8_000_000L, true).finish(60_000_000L)
        assertTrue(done.complete)
        assertFalse(done.running)
        assertTrue(done.canPlay(59999))
    }
}
