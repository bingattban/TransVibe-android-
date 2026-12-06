package com.transvibe.app

import com.transvibe.app.domain.TranslationEngine
import com.transvibe.app.domain.TranslationResult
import com.transvibe.app.translation.TranslationPipeline
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class TranslationCancellationResultTest {
    private class Engine(private val failTarget: String, private val failure: Throwable,
                         private val throwDirectly: Boolean = false) : TranslationEngine {
        val targets = mutableListOf<String>()
        override suspend fun isPackInstalled(sourceLang: String, targetLang: String) = true
        override suspend fun downloadPack(sourceLang: String, targetLang: String) = Result.success(Unit)
        override suspend fun translate(segmentId: String, text: String, sourceLang: String,
                                       targetLang: String): Result<TranslationResult> {
            targets.add(targetLang)
            if (targetLang == failTarget) {
                if (throwDirectly) throw failure
                return Result.failure(failure)
            }
            return Result.success(TranslationResult(segmentId, "translated", sourceLang, targetLang, 1L))
        }
        override fun close() {}
    }

    @Test fun cancelledDirectTranslationResultPropagates() = runTest {
        val cancellation = CancellationException("cancelled")
        val engine = Engine("ar", cancellation)
        try {
            TranslationPipeline(engine).translateSegment("a", "hello", "en")
            fail("Cancellation must propagate")
        } catch (actual: CancellationException) {
            assertSame(cancellation, actual)
        }
        assertEquals(listOf("ar"), engine.targets)
    }

    @Test fun cancelledFirstStageDoesNotStartSecondStage() = runTest {
        val cancellation = CancellationException("cancelled")
        val engine = Engine("en", cancellation)
        try {
            TranslationPipeline(engine).translateSegment("a", "bonjour", "fr")
            fail("Cancellation must propagate")
        } catch (actual: CancellationException) {
            assertSame(cancellation, actual)
        }
        assertEquals(listOf("en"), engine.targets)
    }

    @Test fun cancelledSecondStagePropagates() = runTest {
        val cancellation = CancellationException("cancelled")
        val engine = Engine("ar", cancellation)
        try {
            TranslationPipeline(engine).translateSegment("a", "bonjour", "fr")
            fail("Cancellation must propagate")
        } catch (actual: CancellationException) {
            assertSame(cancellation, actual)
        }
        assertEquals(listOf("en", "ar"), engine.targets)
    }

    @Test fun ordinarySecondStageFailureStillRetainsEnglishIntermediate() = runTest {
        val engine = Engine("ar", IllegalStateException("offline failure"))
        val result = TranslationPipeline(engine).translateSegment("a", "bonjour", "fr")
        assertFalse(result.isFullyComplete)
        assertEquals("translated", result.englishIntermediate)
        assertNull(result.finalArabic)
    }

    @Test fun directlyThrownCancellationRemainsCancellation() = runTest {
        val cancellation = CancellationException("cancelled")
        val engine = Engine("ar", cancellation, true)
        try {
            TranslationPipeline(engine).translateSegment("a", "hello", "en")
            fail("Cancellation must propagate")
        } catch (actual: CancellationException) {
            // Coroutine stack-trace recovery can copy an exception across a suspend boundary.
            // Require the original cancellation or a recovered copy linked to its cause.
            assertEquals(cancellation.message, actual.message)
            assertTrue("Original cancellation must be preserved in the cause chain",
                generateSequence<Throwable>(actual) { current ->
                    current.cause?.takeUnless { it === current }
                }.take(16).any { it === cancellation })
        }
        assertEquals(listOf("ar"), engine.targets)
    }
}
