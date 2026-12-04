package com.transvibe.app

import com.transvibe.app.domain.TranslationEngine
import com.transvibe.app.domain.TranslationResult
import com.transvibe.app.translation.StagedTranslationOutcome
import com.transvibe.app.translation.TranslationPipeline
import com.transvibe.app.translation.TranslationStageStatus
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class TranslationAcceptanceTest {
    private class Engine : TranslationEngine {
        val calls = mutableListOf<Pair<String, String>>()
        var response: (TranslationResult) -> TranslationResult = { it }
        override suspend fun isPackInstalled(sourceLang: String, targetLang: String) = true
        override suspend fun downloadPack(sourceLang: String, targetLang: String): Result<Unit> =
            error("Processing must never download packs")
        override suspend fun translate(segmentId: String, text: String, sourceLang: String, targetLang: String): Result<TranslationResult> {
            calls += sourceLang to targetLang
            return Result.success(response(TranslationResult(segmentId, "translated", sourceLang, targetLang, 1L)))
        }
        override fun close() {}
    }

    @Test fun emptySuccessfulResponseFailsAndIsNotCached() = runTest {
        val engine = Engine()
        val pipeline = TranslationPipeline(engine)
        engine.response = { it.copy(translatedText = " ") }
        val bad = pipeline.translateSegment("a", "Hello", "en")
        assertFalse(bad.isFullyComplete)
        assertTrue(bad.errorMessage.orEmpty().contains("TRANSLATION_INVALID_RESULT"))
        engine.response = { it }
        assertTrue(pipeline.translateSegment("b", "Hello", "en").isFullyComplete)
        assertEquals(2, engine.calls.size)
        assertEquals(0, pipeline.cacheHits)
    }

    @Test fun mismatchedSegmentOrLanguageIsNeverAccepted() = runTest {
        val engine = Engine()
        val pipeline = TranslationPipeline(engine)
        for (mutator in listOf<(TranslationResult) -> TranslationResult>(
            { it.copy(segmentId = "wrong") },
            { it.copy(sourceLanguage = "fr") },
            { it.copy(targetLanguage = "de") }
        )) {
            engine.response = mutator
            assertFalse(pipeline.translateSegment("a", "Hello", "en").isFullyComplete)
        }
        assertEquals(3, engine.calls.size)
        assertEquals(0, pipeline.cacheHits)
    }

    @Test fun invalidStageOneDoesNotEnterStageTwo() = runTest {
        val engine = Engine()
        engine.response = { it.copy(translatedText = "") }
        val outcome = TranslationPipeline(engine).translateSegment("a", "Bonjour", "fr")
        assertEquals(TranslationStageStatus.FAILED, outcome.stage1Status)
        assertEquals(TranslationStageStatus.PENDING, outcome.stage2Status)
        assertEquals(listOf("fr" to "en"), engine.calls)
        assertFalse(outcome.isFullyComplete)
    }

    @Test fun invalidStageTwoPreservesValidIntermediateForRetry() = runTest {
        val engine = Engine()
        engine.response = { if (it.targetLanguage == "ar") it.copy(translatedText = "") else it }
        val outcome = TranslationPipeline(engine).translateSegment("a", "Bonjour", "fr")
        assertEquals("translated", outcome.englishIntermediate)
        assertEquals(TranslationStageStatus.COMPLETED, outcome.stage1Status)
        assertEquals(TranslationStageStatus.FAILED, outcome.stage2Status)
        assertFalse(outcome.isFullyComplete)
    }

    @Test fun completedStatusesAloneDoNotProveReadableOutput() {
        val row = StagedTranslationOutcome("a", "en", "Hello", null,
            TranslationStageStatus.NOT_REQUIRED, TranslationStageStatus.COMPLETED)
        assertFalse(row.isFullyComplete)
        assertFalse(row.copy(finalArabic = " ").isFullyComplete)
        assertFalse(row.copy(finalArabic = "مرحبا", errorMessage = "failed").isFullyComplete)
        assertTrue(row.copy(finalArabic = "مرحبا").isFullyComplete)
    }

    @Test fun arabicRemainsUnchangedAndDoesNotCallEngine() = runTest {
        val engine = Engine()
        val result = TranslationPipeline(engine).translateSegment("a", "نص عربي أصلي", "ar")
        assertTrue(result.isFullyComplete)
        assertEquals("نص عربي أصلي", result.finalArabic)
        assertTrue(engine.calls.isEmpty())
    }
}
