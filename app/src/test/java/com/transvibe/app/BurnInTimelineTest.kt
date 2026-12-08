package com.transvibe.app

import com.transvibe.app.domain.SubtitleCue
import com.transvibe.app.subtitles.BurnInMeasurements
import com.transvibe.app.subtitles.BurnInTimeline
import org.junit.Assert.*
import org.junit.Test

class BurnInTimelineTest {
    private fun cue(id: String, start: Long, end: Long, translated: String? = null) =
        SubtitleCue(cueId = id, sourceSegmentIds = listOf(id), startUs = start, endUs = end,
            originalText = "original", translatedText = translated, modelId = "tiny", engineId = "test")

    @Test fun translatedTextAndGapsUseSavedTiming() {
        val timeline = BurnInTimeline(listOf(cue("a", 10, 20, "مرحبا"), cue("b", 30, 40)))
        assertNull(timeline.textAt(9))
        assertEquals("مرحبا", timeline.textAt(10))
        assertEquals("مرحبا", timeline.textAt(20))
        assertNull(timeline.textAt(21))
        assertEquals("original", timeline.textAt(30))
        assertNull(timeline.textAt(41))
    }

    @Test fun snapshotAndOverlapKeepFirstMatch() {
        val cues = mutableListOf(cue("a", 0, 20, "first"), cue("b", 10, 30, "second"))
        val timeline = BurnInTimeline(cues)
        cues.clear()
        assertEquals("first", timeline.textAt(15))
        assertEquals("second", timeline.textAt(25))
    }

    @Test fun metricsUseActualDurationUnits() {
        val m = BurnInMeasurements(5000, 10_000_000, 100, 200, 4096)
        assertEquals(0.5, m.realTimeFactor, 0.00001)
    }

    @Test(expected = IllegalArgumentException::class)
    fun emptyOutputCannotBeRecordedAsSuccess() {
        BurnInMeasurements(100, 1000, 100, 200, 0)
    }
}
