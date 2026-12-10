package com.transvibe.app

import com.transvibe.app.asr.MoonshineArabicDecodePolicy
import com.transvibe.app.asr.ModelProfiles
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class MoonshineArabicDecodePolicyTest {
    @Test fun fifteenSecondInputIsBoundedWithoutLosingSamples() = runBlocking {
        val sizes = mutableListOf<Int>()
        val parts = MoonshineArabicDecodePolicy.decode(FloatArray(240_000) { 0.1f }, 16000) {
            sizes.add(it.size)
            "نص"
        }
        assertEquals(listOf(128_000, 112_000), sizes)
        assertEquals(listOf(0, 128_000), parts.map { it.firstSample })
        assertEquals(listOf(128_000, 240_000), parts.map { it.endSample })
    }

    @Test fun nearEightSecondInputDoesNotCreateTenMillisecondTail() = runBlocking {
        val sizes = mutableListOf<Int>()
        val parts = MoonshineArabicDecodePolicy.decode(FloatArray(128_160) { 0.1f }, 16000) {
            sizes.add(it.size)
            "نص"
        }
        assertEquals(listOf(64_080, 64_080), sizes)
        assertEquals(listOf(0, 64_080), parts.map { it.firstSample })
        assertEquals(listOf(64_080, 128_160), parts.map { it.endSample })
    }

    @Test fun blankWindowRetriesExactlyTwoHalves() = runBlocking {
        val sizes = mutableListOf<Int>()
        var retries = 0
        val parts = MoonshineArabicDecodePolicy.decode(FloatArray(128_000) { 0.1f }, 16000, { retries++ }) {
            sizes.add(it.size)
            if (it.size == 128_000) "" else "نص"
        }
        assertEquals(listOf(128_000, 64_000, 64_000), sizes)
        assertEquals(1, retries)
        assertEquals(listOf(0, 64_000), parts.map { it.firstSample })
        assertEquals(listOf(64_000, 128_000), parts.map { it.endSample })
    }

    @Test fun partialRetryCannotCertifyAudibleBlank() = runBlocking {
        var calls = 0
        try {
            MoonshineArabicDecodePolicy.decode(FloatArray(128_000) { 0.1f }, 16000) {
                calls++
                if (calls == 2) "نص" else ""
            }
            fail("partial native decode was accepted")
        } catch (e: IllegalStateException) {
            assertTrue(e.message.orEmpty().startsWith("ASR_MOONSHINE_AR_EMPTY_RESULT:"))
        }
        assertEquals(3, calls)
    }

    @Test fun exactSilenceDoesNotCallNative() = runBlocking {
        val parts = MoonshineArabicDecodePolicy.decode(FloatArray(16000), 16000) {
            error("silence must not call native")
        }
        assertTrue(parts.isEmpty())
    }

    @Test fun cancellationNeverBecomesBlankOrRetry() = runBlocking {
        var calls = 0
        try {
            MoonshineArabicDecodePolicy.decode(FloatArray(128_000) { 0.1f }, 16000) {
                calls++
                throw CancellationException("cancelled")
            }
            fail("cancellation swallowed")
        } catch (_: CancellationException) {}
        assertEquals(1, calls)
    }

    @Test fun shortAudibleBlankFailsWithoutUnboundedRetries() = runBlocking {
        var calls = 0
        try {
            MoonshineArabicDecodePolicy.decode(FloatArray(16000) { 0.1f }, 16000) {
                calls++
                ""
            }
            fail("blank short window was accepted")
        } catch (e: IllegalStateException) {
            assertTrue(e.message.orEmpty().startsWith("ASR_MOONSHINE_AR_EMPTY_RESULT:"))
        }
        assertEquals(1, calls)
    }

    @Test fun arabicProfileVersionAndLimitAreIsolated() {
        assertEquals(3, ModelProfiles.MOONSHINE_BASE_AR.profileVersion)
        assertEquals(8000L, ModelProfiles.MOONSHINE_BASE_AR.maxChunkDurationMs)
        assertEquals(15000L, ModelProfiles.MOONSHINE_TINY_EN.maxChunkDurationMs)
        assertEquals(2, ModelProfiles.WHISPER_TINY.profileVersion)
        assertEquals(2, ModelProfiles.MOONSHINE_TINY_EN.profileVersion)
        assertEquals(1, ModelProfiles.WHISPER_BASE.profileVersion)
    }
}
