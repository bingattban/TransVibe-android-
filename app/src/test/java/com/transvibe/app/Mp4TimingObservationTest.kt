package com.transvibe.app

import com.transvibe.app.subtitles.Mp4TimingObservation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class Mp4TimingObservationTest {
    @Test fun reportsSignedDurationDifferences() {
        val timing = Mp4TimingObservation(10_000_000L, 9_900_000L, 10_000_000L, 10_050_000L)
        assertEquals(-100_000L, timing.videoDeltaUs!!)
        assertEquals(50_000L, timing.audioDeltaUs!!)
        assertEquals(150_000L, timing.outputTrackDurationGapUs!!)
    }
    @Test fun missingMetadataIsNotZeroDifference() {
        val timing = Mp4TimingObservation(null, 10L, 0L, null)
        assertNull(timing.videoDeltaUs)
        assertNull(timing.audioDeltaUs)
        assertNull(timing.outputTrackDurationGapUs)
    }
    @Test fun equalPositiveDurationsHaveZeroDifference() {
        val timing = Mp4TimingObservation(100L, 100L, 100L, 100L)
        assertEquals(0L, timing.videoDeltaUs!!)
        assertEquals(0L, timing.audioDeltaUs!!)
        assertEquals(0L, timing.outputTrackDurationGapUs!!)
    }
    @Test fun missingAudioDoesNotHideVideoDifference() {
        val timing = Mp4TimingObservation(100L, 101L, null, null)
        assertEquals(1L, timing.videoDeltaUs!!)
        assertNull(timing.audioDeltaUs)
        assertNull(timing.outputTrackDurationGapUs)
    }
}
