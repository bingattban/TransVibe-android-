package com.transvibe.app

import com.transvibe.app.asr.ModelProfiles
import com.transvibe.app.domain.*
import com.transvibe.app.persistence.JobEntity
import com.transvibe.app.processing.*
import com.transvibe.app.translation.TranslationPipeline
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class VerifiedRangeExecutorTest {
    private val profile = ModelProfiles.WHISPER_TINY
    private val range = MediaTimeRange(40_000_000L, 41_000_000L)
    private val job = JobEntity("j", "uri", "title", "media", 100_000_000L,
        0, profile.modelId, "test", profile.modelId, "sha", "ar", "ar", 1, profile.profileVersion,
        "RECOGNIZING", 8_000_000L, null, null, 0L, 0L, 8_000_000L)

    private class FakeAsr(private val modelId: String, private val empty: Boolean = false) : AsrEngine {
        override val engineId = "test"
        override fun supportedCapabilities(model: ModelDefinition) = emptySet<String>()
        override suspend fun open(model: ModelDefinition, installedPath: String, profile: ModelProfile) = Result.success(Unit)
        override suspend fun transcribe(segment: AudioSegment, languageHint: String?): Result<AsrResult> {
            val rows = if (empty) emptyList() else listOf(TranscriptSegment(
                "native", segment.index, segment.startUs, segment.endUs, "مرحبا", "ar",
                engineId = engineId, modelId = modelId))
            return Result.success(AsrResult(rows, "ar", 0L, engineId, modelId))
        }
        override fun cancelActive() {}
        override fun close() {}
    }

    private val vad = object : VadEngine {
        override suspend fun detectSpeechRegions(samples16k: FloatArray, baseOffsetUs: Long,
            profile: ModelProfile) = if (samples16k.all { it == 0f }) emptyList()
            else listOf(SpeechRegion(baseOffsetUs, baseOffsetUs + 1_000_000L, 1f))
        override fun close() {}
    }
    private val translation = object : TranslationEngine {
        override suspend fun isPackInstalled(sourceLang: String, targetLang: String) = false
        override suspend fun downloadPack(sourceLang: String, targetLang: String): Result<Unit> = error("unexpected download")
        override suspend fun translate(segmentId: String, text: String, sourceLang: String,
            targetLang: String): Result<TranslationResult> = error("Arabic must be preserved")
        override fun close() {}
    }

    @Test fun recognizedArabicIsSavedTogetherWithVerifiedTranslation() = runBlocking {
        var commits = 0
        val executor = VerifiedRangeExecutor(FakeAsr(profile.modelId), vad, TranslationPipeline(translation),
            { error("unexpected pack") }, { 0L }) { j, r, segments, translations ->
            commits++
            assertEquals(job, j)
            assertEquals(range, r)
            assertEquals("j_10_0", segments.single().segmentId)
            assertEquals("مرحبا", translations.single().translatedText)
            assertNotNull(translations.single().inputFingerprint)
        }
        assertEquals(1, executor.execute(job, profile,
            VerifiedRangePcm(range, range.startUs, FloatArray(16_000) { 0.1f }), 10))
        assertEquals(1, commits)
    }

    @Test fun exactSilenceCanCommitZeroRows() = runBlocking {
        var commits = 0
        val executor = VerifiedRangeExecutor(FakeAsr(profile.modelId), vad, TranslationPipeline(translation),
            {}, { 0L }) { _, _, s, t -> commits++; assertTrue(s.isEmpty()); assertTrue(t.isEmpty()) }
        assertEquals(0, executor.execute(job, profile,
            VerifiedRangePcm(range, range.startUs, FloatArray(16_000)), 10))
        assertEquals(1, commits)
    }

    @Test fun emptyAsrCannotCommitAudibleRange() = runBlocking {
        val executor = VerifiedRangeExecutor(FakeAsr(profile.modelId, empty = true), vad,
            TranslationPipeline(translation), {}, { 0L }) { _, _, _, _ -> fail("unexpected commit") }
        try {
            executor.execute(job, profile, VerifiedRangePcm(range, range.startUs, FloatArray(16_000) { 0.1f }), 10)
            fail("empty ASR accepted")
        } catch (e: IllegalArgumentException) { assertEquals("RANGE_ASR_EMPTY", e.message) }
    }

    @Test fun wrongProfileRejectedBeforeCommit() = runBlocking {
        val executor = VerifiedRangeExecutor(FakeAsr(profile.modelId), vad,
            TranslationPipeline(translation), {}, { 0L }) { _, _, _, _ -> fail("unexpected commit") }
        try {
            executor.execute(job, profile.copy(profileVersion = profile.profileVersion + 1),
                VerifiedRangePcm(range, range.startUs, FloatArray(16_000)), 10)
            fail("wrong profile accepted")
        } catch (_: IllegalArgumentException) {}
    }
}
