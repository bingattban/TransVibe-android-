package com.transvibe.app

import com.transvibe.app.domain.DecodedAudioFrame
import com.transvibe.app.media.PcmRangeClipper
import org.junit.Assert.*
import org.junit.Test

class PcmRangeClipperTest {
    private val stereo = DecodedAudioFrame(1_000_000L, 1000, 2,
        shortArrayOf(0, 10, 1, 11, 2, 12, 3, 13, 4, 14, 5, 15))

    @Test fun clipsPrerollAndExclusiveEndWithoutSplittingStereo() {
        val clipped = PcmRangeClipper.clip(stereo, 1_002_000L, 1_004_000L)!!
        assertEquals(1_002_000L, clipped.ptsUs)
        assertArrayEquals(shortArrayOf(2, 12, 3, 13), clipped.pcm16)
        assertEquals(2, clipped.channelCount)
    }

    @Test fun fractionalSampleBoundRoundsUpWithoutAdmittingEarlierSample() {
        val clipped = PcmRangeClipper.clip(stereo, 1_001_001L, 1_003_001L)!!
        assertEquals(1_002_000L, clipped.ptsUs)
        assertArrayEquals(shortArrayOf(2, 12, 3, 13), clipped.pcm16)
    }

    @Test fun distantAndEmptyRangesDoNotAllocateAudio() {
        assertNull(PcmRangeClipper.clip(stereo, Long.MAX_VALUE - 1, Long.MAX_VALUE))
        assertNull(PcmRangeClipper.clip(stereo, 0L, 1_000_000L))
        assertNull(PcmRangeClipper.clip(stereo, 1_006_000L))
    }

    @Test fun sequentialWholeFrameIsReusedWithoutCopy() {
        assertSame(stereo, PcmRangeClipper.clip(stereo, 0L))
        assertSame(stereo, PcmRangeClipper.clip(stereo, 1_000_000L, 1_006_000L))
    }

    @Test fun nonIntegerSamplePeriodAndAdjacentRangesPartitionSamples() {
        val mono = DecodedAudioFrame(0L, 44_100, 1, ShortArray(100) { it.toShort() })
        val a = PcmRangeClipper.clip(mono, 0L, 1000L)!!
        val b = PcmRangeClipper.clip(mono, 1000L)!!
        assertArrayEquals(mono.pcm16, a.pcm16 + b.pcm16)
        assertTrue(b.ptsUs >= 1000L)
    }

    @Test fun malformedInterleavingAndInvalidRangesFailClosed() {
        for (block in listOf<() -> Unit>(
            { PcmRangeClipper.clip(stereo.copy(pcm16 = shortArrayOf(1)), 0L) },
            { PcmRangeClipper.clip(stereo, 5L, 5L) },
            { PcmRangeClipper.clip(stereo.copy(sampleRateHz = 0), 0L) }
        )) {
            try {
                block()
                fail("Invalid PCM or bounds accepted")
            } catch (_: IllegalArgumentException) { }
        }
    }
}
