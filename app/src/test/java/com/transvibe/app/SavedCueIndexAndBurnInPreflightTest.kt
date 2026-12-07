package com.transvibe.app

import com.transvibe.app.domain.SubtitleCue
import com.transvibe.app.subtitles.SavedCueIndex
import com.transvibe.app.subtitles.VideoBurnInPreflight
import org.junit.Assert.*
import org.junit.Test

class SavedCueIndexAndBurnInPreflightTest {
    private fun cue(id: String, start: Long, end: Long, text: String = "hello") = SubtitleCue(
        cueId = id, sourceSegmentIds = listOf(id), startUs = start, endUs = end,
        originalText = text, translatedText = null, modelId = "tiny", engineId = "test"
    )

    @Test fun indexedLookupMatchesInclusiveOriginalAtBoundariesAndGaps() {
        val cues = (0..9999).map { cue("c$it", it * 10L, it * 10L + 5L) }
        val index = SavedCueIndex(cues)
        for (pos in listOf(-1L, 0L, 5L, 6L, 10L, 50_005L, 99_995L, 99_996L)) {
            assertEquals(cues.firstOrNull { pos in it.startUs..it.endUs }, index.find(pos))
        }
    }

    @Test fun overlapAndUnsortedKeepFirstMatch() {
        val a = cue("a", 10, 20)
        val b = cue("b", 0, 15)
        val c = cue("c", 20, 30)
        for (cues in listOf(listOf(a,b,c), listOf(b,a,c), emptyList())) {
            val index = SavedCueIndex(cues)
            for (pos in 0L..31L) assertEquals(cues.firstOrNull { pos in it.startUs..it.endUs }, index.find(pos))
        }
    }

    private fun check(cues: List<SubtitleCue> = listOf(cue("a", 0, 50)),
                      active: String? = "j", completed: Boolean = true,
                      uri: String? = "content://test/video", duration: Long = 100) =
        VideoBurnInPreflight.rejection("j", "j", active, uri, duration, completed, cues)

    @Test fun validatesReadySavedJob() { assertNull(check()) }

    @Test fun rejectsWrongJobMissingMediaAndIncompleteJob() {
        assertEquals("MP4_JOB_MISMATCH", check(active = "other"))
        assertEquals("MP4_MEDIA_UNAVAILABLE", check(uri = null))
        assertEquals("MP4_JOB_NOT_COMPLETED", check(completed = false))
    }

    @Test fun rejectsEmptyInvalidOrOutOfRangeCues() {
        assertEquals("MP4_NO_SUBTITLES", check(cues = emptyList()))
        assertEquals("MP4_INVALID_SUBTITLES", check(cues = listOf(cue("a", -1, 2))))
        assertEquals("MP4_INVALID_SUBTITLES", check(cues = listOf(cue("a", 1, 1))))
        assertEquals("MP4_INVALID_SUBTITLES", check(cues = listOf(cue("a", 1, 101))))
        assertEquals("MP4_INVALID_SUBTITLES", check(cues = listOf(cue("a", 1, 2, ""))))
    }
}
