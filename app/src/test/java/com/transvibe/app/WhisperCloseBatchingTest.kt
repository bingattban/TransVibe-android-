package com.transvibe.app

import com.transvibe.app.domain.SpeechRegion
import com.transvibe.app.processing.WhisperSpeechBatching
import org.junit.Assert.*
import org.junit.Test

class WhisperCloseBatchingTest {
    private val nearby = listOf(
        SpeechRegion(0L, 5_000_000L, .9f),
        SpeechRegion(5_400_000L, 10_400_000L, .8f),
        SpeechRegion(10_800_000L, 16_000_000L, .7f)
    )

    @Test fun explicitBaseAndSmallReduceThreeRegionsToOneWithoutCompressingTime() {
        for (model in listOf("whisper-base", "whisper-small")) {
            val result = WhisperSpeechBatching.group(model, nearby, 20_000L, "en")
            assertEquals(listOf(SpeechRegion(0L, 16_000_000L, .7f)), result)
        }
    }

    @Test fun autoUnknownAndOtherModelsKeepPreviousBehavior() {
        for (model in listOf("whisper-base", "whisper-small")) {
            for (source in listOf("auto", "unknown", "")) {
                assertEquals(nearby, WhisperSpeechBatching.group(model, nearby, 20_000L, source))
            }
        }
        for (model in listOf("whisper-tiny", "whisper-medium", "whisper-large-v3-turbo",
            "moonshine-base-ar", "moonshine-tiny-en", "sensevoice-small-int8")) {
            assertEquals(nearby, WhisperSpeechBatching.group(model, nearby, 20_000L, "en"))
        }
    }

    @Test fun modelAndMemoryCapsRemainInForce() {
        for (model in listOf("whisper-base", "whisper-small")) {
            val result = WhisperSpeechBatching.group(model, nearby, 12_000L, "ar")
            assertEquals(2, result.size)
            assertEquals(0L, result.first().startUs)
            assertEquals(10_400_000L, result.first().endUs)
            assertEquals(nearby.last(), result.last())
            val long = listOf(SpeechRegion(0L, 11_000_000L, .9f),
                SpeechRegion(11_300_000L, 22_000_000L, .8f))
            assertEquals(long, WhisperSpeechBatching.group(model, long, 25_000L, "en"))
        }
    }

    @Test fun longerPausesBetweenLongRegionsRemainSeparate() {
        val input = listOf(SpeechRegion(0L, 5_000_000L, .9f),
            SpeechRegion(5_501_000L, 10_501_000L, .8f))
        assertEquals(input, WhisperSpeechBatching.group("whisper-small", input, 20_000L, "en"))
    }

    @Test fun exactGapBoundaryAndNonzeroMediaOffsetArePreserved() {
        val input = listOf(SpeechRegion(30_000_000L, 35_000_000L, .9f),
            SpeechRegion(35_500_000L, 41_000_000L, .8f))
        assertEquals(listOf(SpeechRegion(30_000_000L, 41_000_000L, .8f)),
            WhisperSpeechBatching.group("whisper-base", input, 20_000L, "fr"))
    }
}
