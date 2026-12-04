package com.transvibe.app

import com.transvibe.app.processing.ProgressivePlayback
import com.transvibe.app.processing.ProgressiveSeekPolicy
import org.junit.Assert.*
import org.junit.Test

class ProgressiveSeekPolicyTest {
    private val ready = ProgressivePlayback("job").advance(20_000_000L, true)

    @Test fun futureSeekWaitsButBackwardSeekIsAvailable() {
        assertTrue(ProgressiveSeekPolicy.canSeek(ready, 5_000L))
        assertFalse(ProgressiveSeekPolicy.canSeek(ready, 30_000L))
        assertFalse(ProgressiveSeekPolicy.canSeek(null, 0L))
        assertTrue(ProgressiveSeekPolicy.canSeek(ready.advance(40_000_000L, true), 30_000L))
    }

    @Test fun stallResumeRequiresThreeSecondsLead() {
        assertTrue(ProgressiveSeekPolicy.canResume(ready, 17_000L, 60_000L))
        assertFalse(ProgressiveSeekPolicy.canResume(ready, 18_000L, 60_000L))
        assertEquals(2_000L, ProgressiveSeekPolicy.aheadMs(ready, 18_000L))
        assertEquals(0L, ProgressiveSeekPolicy.aheadMs(ready, 25_000L))
    }

    @Test fun completedShortTailCanResumeWithoutFullLead() {
        val done = ready.finish(20_500_000L)
        assertTrue(ProgressiveSeekPolicy.canResume(done, 20_000L, 20_500L))
        assertFalse(ProgressiveSeekPolicy.canResume(null, 0L, 500L))
    }

    @Test fun seekIsClampedToMediaDuration() {
        assertEquals(0L, ProgressiveSeekPolicy.clamp(-1L, 30_000L))
        assertEquals(30_000L, ProgressiveSeekPolicy.clamp(50_000L, 30_000L))
        assertEquals(0L, ProgressiveSeekPolicy.clamp(10L, -1L))
    }

    @Test fun silenceWithoutFirstCueNeverUnlocksSeek() {
        val silent = ProgressivePlayback("job").advance(20_000_000L, false)
        assertFalse(ProgressiveSeekPolicy.canSeek(silent, 0L))
        assertFalse(ProgressiveSeekPolicy.canResume(silent, 0L, 30_000L))
    }
}
