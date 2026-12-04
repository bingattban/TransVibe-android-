package com.transvibe.app

import com.transvibe.app.persistence.JobEntity
import com.transvibe.app.persistence.TranscriptSegmentEntity
import com.transvibe.app.persistence.TranslationEntity
import com.transvibe.app.translation.TranslationRoutingPolicy
import com.transvibe.app.translation.TranslationReusePolicy
import org.junit.Assert.*
import org.junit.Test

class TranslationReusePolicyTest {
    private val job = JobEntity("job", "uri", "video", "media", 10_000L, 0,
        "model", "engine", "model", "sha", "fr", "ar", 1, 1, "FAILED", 0L,
        null, null, 1L, 1L)
    private val segment = TranscriptSegmentEntity("seg", "job", 0, 0, 0L, 9000L,
        "Bonjour", "fr", "engine", "model")
    private val route = TranslationRoutingPolicy.planRoute("fr", "ar")
    private val fp = TranslationReusePolicy.fingerprint(job, segment, route)
    private val saved = TranslationEntity("seg", "job", "fr", "ar", "Hello", "مرحبا",
        "COMPLETED", "COMPLETED", 1L, fp)

    @Test fun exactCompletedRowCanBeReused() {
        assertNotNull(fp)
        assertTrue(TranslationReusePolicy.completed(saved, segment, route, fp))
    }

    @Test fun legacyRowsAndBlankOutputsAreNotReused() {
        assertFalse(TranslationReusePolicy.completed(saved.copy(inputFingerprint = null), segment, route, fp))
        assertFalse(TranslationReusePolicy.completed(saved.copy(translatedText = " "), segment, route, fp))
        assertFalse(TranslationReusePolicy.completed(saved.copy(sourceLanguage = "de"), segment, route, fp))
        assertFalse(TranslationReusePolicy.completed(saved.copy(jobId = "other"), segment, route, fp))
    }

    @Test fun changedInputChangesFingerprint() {
        for (changed in listOf(segment.copy(originalText = "Salut"), segment.copy(startUs = 1L))) {
            val changedFp = TranslationReusePolicy.fingerprint(job, changed, route)
            assertNotEquals(fp, changedFp)
            assertFalse(TranslationReusePolicy.completed(saved, changed, route, changedFp))
        }
        assertNotEquals(fp, TranslationReusePolicy.fingerprint(job.copy(modelSha256 = "new-sha"), segment, route))
        assertNotEquals(fp, TranslationReusePolicy.fingerprint(job.copy(profileVersion = 2), segment, route))
        assertNull(TranslationReusePolicy.fingerprint(job.copy(modelSha256 = null), segment, route))
        assertNull(TranslationReusePolicy.fingerprint(job, segment.copy(modelId = "other"), route))
    }

    @Test fun stageTwoFailureOnlyReusesVerifiedEnglishIntermediate() {
        val failed = saved.copy(stage2Status = "FAILED", translatedText = null)
        assertFalse(TranslationReusePolicy.completed(failed, segment, route, fp))
        assertEquals("Hello", TranslationReusePolicy.intermediate(failed, segment, route, fp))
        assertNull(TranslationReusePolicy.intermediate(failed.copy(stage1Status = "FAILED"), segment, route, fp))
        assertNull(TranslationReusePolicy.intermediate(failed.copy(inputFingerprint = null), segment, route, fp))
    }

    @Test fun arabicAndEnglishRequireCorrectRouteStatusesAndExactSource() {
        val arabic = segment.copy(originalText = "مرحبا", detectedLanguage = "ar")
        val ar = TranslationRoutingPolicy.planRoute("ar", "ar")
        val arFp = TranslationReusePolicy.fingerprint(job, arabic, ar)
        val arRow = saved.copy(sourceLanguage = "ar", englishIntermediateText = null,
            stage1Status = "NOT_REQUIRED", stage2Status = "NOT_REQUIRED", inputFingerprint = arFp)
        assertTrue(TranslationReusePolicy.completed(arRow, arabic, ar, arFp))
        assertFalse(TranslationReusePolicy.completed(arRow.copy(translatedText = "مختلف"), arabic, ar, arFp))
        val en = TranslationRoutingPolicy.planRoute("en", "ar")
        val enFp = TranslationReusePolicy.fingerprint(job, segment, en)
        val enRow = saved.copy(sourceLanguage = "en", englishIntermediateText = segment.originalText,
            stage1Status = "NOT_REQUIRED", inputFingerprint = enFp)
        assertTrue(TranslationReusePolicy.completed(enRow, segment, en, enFp))
        assertFalse(TranslationReusePolicy.completed(enRow.copy(englishIntermediateText = "wrong"), segment, en, enFp))
    }
}
