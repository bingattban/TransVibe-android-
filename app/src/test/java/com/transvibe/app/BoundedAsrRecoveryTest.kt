package com.transvibe.app

import com.transvibe.app.asr.MoonshineEnglishDecodePolicy
import com.transvibe.app.asr.WhisperAutoLanguageRecovery
import com.transvibe.app.nativebridge.NativeWhisperSegment
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class BoundedAsrRecoveryTest {
    private val audio = FloatArray(128_000) { 0.1f }
    private val allowed = setOf("auto", "en", "ar")
    private val disputed = arrayOf(NativeWhisperSegment(0, 8000, "original", "hi"))

    @Test fun unsupportedTinyAutoRetriesBothHalvesAndPreservesOffsets() = runBlocking {
        val calls = mutableListOf<Int>()
        val decisions = mutableListOf<Boolean>()
        val result = WhisperAutoLanguageRecovery.recover(audio, 16000, "auto", allowed,
            disputed, { decisions.add(it) }) {
            calls.add(it.size)
            arrayOf(NativeWhisperSegment(0, 4000, "recognized", "en"))
        }
        assertEquals(listOf(64000, 64000), calls)
        assertEquals(listOf(true), decisions)
        assertEquals(listOf(0L, 4000L), result.map { it.startMs })
        assertEquals(listOf(4000L, 8000L), result.map { it.endMs })
        assertEquals(listOf("en", "en"), result.map { it.detectedLanguage })
    }

    @Test fun supportedAndExplicitLanguagesAreNeverRetried() = runBlocking {
        val supported = arrayOf(NativeWhisperSegment(0, 8000, "recognized", "en"))
        assertSame(supported, WhisperAutoLanguageRecovery.recover(audio, 16000, "auto", allowed, supported) {
            error("unexpected decode")
        })
        assertSame(disputed, WhisperAutoLanguageRecovery.recover(audio, 16000, "en", allowed, disputed) {
            error("explicit source must remain authoritative")
        })
    }

    @Test fun disagreeingOrInvalidRetryRetainsOriginal() = runBlocking {
        var calls = 0
        val decisions = mutableListOf<Boolean>()
        val result = WhisperAutoLanguageRecovery.recover(audio, 16000, "auto", allowed,
            disputed, { decisions.add(it) }) {
            calls++
            arrayOf(NativeWhisperSegment(0, 4000, "recognized", if (calls == 1) "en" else "ar"))
        }
        assertSame(disputed, result)
        assertEquals(listOf(false), decisions)
        assertSame(disputed, WhisperAutoLanguageRecovery.recover(audio, 16000, "auto", allowed, disputed) {
            arrayOf(NativeWhisperSegment(0, 5000, "outside window", "en"))
        })
        assertSame(disputed, WhisperAutoLanguageRecovery.recover(audio, 16000, "auto", allowed, disputed) {
            emptyArray()
        })
    }

    @Test fun englishBlankRecoveryPreservesAllSamplesOrFails() = runBlocking {
        val sizes = mutableListOf<Int>()
        val parts = MoonshineEnglishDecodePolicy.decode(audio, 16000) {
            sizes.add(it.size)
            if (it.size == audio.size) "" else "recognized"
        }
        assertEquals(listOf(128000, 64000, 64000), sizes)
        assertEquals(listOf(0, 64000), parts.map { it.firstSample })
        assertEquals(listOf(64000, 128000), parts.map { it.endSample })
        var calls = 0
        try {
            MoonshineEnglishDecodePolicy.decode(audio, 16000) {
                calls++
                if (calls == 2) "recognized" else ""
            }
            fail("partial result accepted")
        } catch (e: IllegalStateException) {
            assertTrue(e.message.orEmpty().startsWith("ASR_MOONSHINE_EN_EMPTY_RESULT:"))
        }
        assertEquals(3, calls)
    }

    @Test fun englishSuccessAndExactSilenceDoNotTriggerRetry() = runBlocking {
        var calls = 0
        val parts = MoonshineEnglishDecodePolicy.decode(audio, 16000) {
            calls++
            "complete"
        }
        assertEquals(1, calls)
        assertEquals(audio.size, parts.single().endSample)
        assertTrue(MoonshineEnglishDecodePolicy.decode(FloatArray(16000), 16000) {
            error("digital silence")
        }.isEmpty())
    }

    @Test fun cancellationIsNotConvertedToSuccessfulRecovery() = runBlocking {
        try {
            WhisperAutoLanguageRecovery.recover(audio, 16000, "auto", allowed, disputed) {
                throw CancellationException("cancel")
            }
            fail("cancellation swallowed")
        } catch (_: CancellationException) {}
        try {
            MoonshineEnglishDecodePolicy.decode(audio, 16000) {
                throw CancellationException("cancel")
            }
            fail("cancellation swallowed")
        } catch (_: CancellationException) {}
    }
}
