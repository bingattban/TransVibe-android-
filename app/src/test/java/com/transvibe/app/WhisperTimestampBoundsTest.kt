package com.transvibe.app

import com.transvibe.app.asr.WhisperTimestampBounds
import org.junit.Assert.*
import org.junit.Test

class WhisperTimestampBoundsTest {
    @Test fun validOffsetsKeepAbsoluteTime() {
        assertEquals(12_100_000L to 12_900_000L,
            WhisperTimestampBounds.clip(12_000_000L, 15_000_000L, 100L, 900L))
    }

    @Test fun partialIntervalsClipToActualChunk() {
        assertEquals(12_000_000L to 12_800_000L,
            WhisperTimestampBounds.clip(12_000_000L, 15_000_000L, -100L, 800L))
        assertEquals(14_900_000L to 15_000_000L,
            WhisperTimestampBounds.clip(12_000_000L, 15_000_000L, 2900L, 5000L))
    }

    @Test fun outsideEmptyAndReversedIntervalsNeverInventTiming() {
        for ((start, end) in listOf(3000L to 4000L, 4000L to 5000L,
                -100L to 0L, 100L to 100L, 200L to 100L)) {
            assertNull(WhisperTimestampBounds.clip(12_000_000L, 15_000_000L, start, end))
        }
        assertNull(WhisperTimestampBounds.clip(0L, 0L, 0L, 1L))
        assertNull(WhisperTimestampBounds.clip(-1L, 1000L, 0L, 1L))
    }

    @Test fun extremeOffsetsCannotOverflow() {
        assertEquals(0L to 500L, WhisperTimestampBounds.clip(0L, 500L, Long.MIN_VALUE, Long.MAX_VALUE))
        assertNull(WhisperTimestampBounds.clip(0L, 500L, Long.MAX_VALUE - 1L, Long.MAX_VALUE))
        assertEquals(Long.MAX_VALUE - 500L to Long.MAX_VALUE,
            WhisperTimestampBounds.clip(Long.MAX_VALUE - 500L, Long.MAX_VALUE, 0L, 1L))
    }
}
