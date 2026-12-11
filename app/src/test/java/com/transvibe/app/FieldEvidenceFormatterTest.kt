package com.transvibe.app

import com.transvibe.app.diagnostics.FieldEvidenceFormatter
import com.transvibe.app.domain.SubtitleCue
import com.transvibe.app.persistence.JobEntity
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class FieldEvidenceFormatterTest {
    private val job = JobEntity(
        jobId = "1234abcd-test", mediaUriString = "private-uri", mediaTitle = "private-title",
        mediaFingerprint = "private-fingerprint", durationUs = 2_000_000L, selectedAudioTrackIndex = 0,
        selectedModelId = "whisper-base", actualEngineId = "whisper", actualModelId = "whisper-base",
        modelSha256 = "test-hash", sourceLanguageSetting = "en", targetLanguageSetting = "ar",
        preprocessingVersion = 4, profileVersion = 1, state = "COMPLETED", lastCheckpointUs = 2_000_000L,
        errorCode = null, errorMessage = null, createdAtMs = 0L, updatedAtMs = 1L
    )
    private fun cue(start: Long, end: Long, original: String, arabic: String?) =
        SubtitleCue("private-cue", emptyList(), start, end, original, arabic,
            userEditedOriginal = "manual original", userEditedTranslation = "manual translation",
            modelId = job.actualModelId, engineId = job.actualEngineId)

    @Test fun chronologicalMachineTextAndMissingTranslationArePreserved() {
        val payload = FieldEvidenceFormatter.format(job, listOf(
            cue(1_000_000, 2_000_000, "second", null),
            cue(0, 1_000_000, "first\nline", "الأول")))
        val root = Json.parseToJsonElement(payload).jsonObject
        assertEquals("1234abcd", root.getValue("jobToken").jsonPrimitive.content)
        assertEquals(2000L, root.getValue("audioMs").jsonPrimitive.long)
        val cues = root.getValue("cues").jsonArray
        assertEquals("first\nline", cues[0].jsonObject.getValue("original").jsonPrimitive.content)
        assertEquals("الأول", cues[0].jsonObject.getValue("arabic").jsonPrimitive.content)
        assertEquals(JsonNull, cues[1].jsonObject.getValue("arabic"))
        assertFalse(payload.contains("manual"))
        assertFalse(payload.contains("private-"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun incompleteJobIsRejected() {
        FieldEvidenceFormatter.format(job.copy(state = "FAILED"), emptyList())
    }

    @Test(expected = IllegalArgumentException::class)
    fun cueOutsideMediaBoundsIsRejected() {
        FieldEvidenceFormatter.format(job, listOf(cue(0, 2_000_001, "hello", "مرحبا")))
    }

    @Test(expected = IllegalArgumentException::class)
    fun mismatchedModelIsRejected() {
        FieldEvidenceFormatter.format(job, listOf(cue(0, 1_000_000, "hello", "مرحبا").copy(modelId = "whisper-small")))
    }
}
