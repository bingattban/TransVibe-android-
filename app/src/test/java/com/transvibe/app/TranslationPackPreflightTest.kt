package com.transvibe.app

import com.transvibe.app.translation.TranslationPackPreflight
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class TranslationPackPreflightTest {
    @Test fun autoAndOriginalOnlyDoNotRequirePacks() = runTest {
        for ((src, dst) in listOf("auto" to "ar", "unknown" to "ar", "ar" to "ar", "en" to "original")) {
            assertTrue(TranslationPackPreflight.check(src, dst) { _, _ -> error("unexpected check") }.isSuccess)
        }
    }

    @Test fun directMissingPackFailsBeforeInference() = runTest {
        val result = TranslationPackPreflight.check("en", "ar") { src, dst ->
            assertEquals("en" to "ar", src to dst)
            false
        }
        assertEquals("TRANSLATION_PACK_MISSING: en->ar. Download the offline pack before starting.",
            result.exceptionOrNull()?.message)
    }

    @Test fun twoStageRouteChecksBothPairsAndStopsOnMissingPack() = runTest {
        val seen = mutableListOf<Pair<String, String>>()
        val result = TranslationPackPreflight.check("zh", "ar") { src, dst ->
            seen.add(src to dst)
            src == "zh"
        }
        assertEquals(listOf("zh" to "en", "en" to "ar"), seen)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("en->ar"))
        assertTrue(TranslationPackPreflight.check("fr", "ar") { _, _ -> true }.isSuccess)
    }

    @Test fun timeoutAndCancellationAreDistinct() = runTest {
        val result = TranslationPackPreflight.check("en", "ar") { _, _ -> delay(60_000L); true }
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("TRANSLATION_PACK_CHECK_TIMEOUT"))
        try {
            TranslationPackPreflight.check("en", "ar") { _, _ -> throw CancellationException("cancel") }
            fail("Cancellation swallowed")
        } catch (_: CancellationException) {}
    }
}
