package com.transvibe.app

import com.transvibe.app.asr.ModelProfiles
import com.transvibe.app.media.RmsSpeechRegions
import com.transvibe.app.media.SileroSpeechRegions
import org.junit.Assert.*
import org.junit.Test

class RmsSpeechRegionsTest {
    private val profile = ModelProfiles.MOONSHINE_BASE_AR
    private val base = 10_000_000L

    @Test fun continuousSpeechWithShortTailIsBalancedAndBounded() {
        val regions = RmsSpeechRegions.plan(FloatArray(128_160) { 0.1f }, base, profile)
        assertEquals(2, regions.size)
        assertEquals(base, regions.first().startUs)
        assertEquals(base + 8_010_000L, regions.last().endUs)
        assertEquals(regions.first().endUs, regions.last().startUs)
        assertTrue(regions.all { it.endUs - it.startUs in 500_000L..8_000_000L })
    }

    @Test fun longSpeechHasNoPaddingOverlapOrLostTime() {
        val regions = RmsSpeechRegions.plan(FloatArray(320_000) { 0.1f }, base, profile)
        assertEquals(3, regions.size)
        assertEquals(base, regions.first().startUs)
        assertEquals(base + 20_000_000L, regions.last().endUs)
        assertTrue(regions.zipWithNext().all { (a, b) -> a.endUs == b.startUs })
        assertTrue(regions.all { it.endUs - it.startUs <= 8_000_000L })
    }

    @Test fun overlappingPaddingIsMergedAndRealSilenceGapIsRetained() {
        val close = FloatArray(64_000)
        close.fill(0.1f, 0, 16_000)
        close.fill(0.1f, 20_000, 32_000)
        val custom = profile.copy(vadSilenceMs = 120L)
        assertEquals(1, RmsSpeechRegions.plan(close, base, custom).size)
        val distant = FloatArray(64_000)
        distant.fill(0.1f, 0, 16_000)
        distant.fill(0.1f, 48_000, 64_000)
        val regions = RmsSpeechRegions.plan(distant, base, profile)
        assertEquals(2, regions.size)
        assertTrue(regions[0].endUs < regions[1].startUs)
        assertEquals(base + 4_000_000L, regions.last().endUs)
    }

    @Test fun silenceAndEmptyInputAreNotSpeech() {
        assertTrue(RmsSpeechRegions.plan(FloatArray(16000), base, profile).isEmpty())
        assertTrue(RmsSpeechRegions.plan(FloatArray(0), base, profile).isEmpty())
    }

    @Test fun nativeDefaultDoesNotChangeItsExistingSplitPolicy() {
        val native = SileroSpeechRegions.plan(listOf(0L to 128_160L), 128_160, base, 0L, 8000L)
        assertEquals(base + 8_000_000L, native.first().endUs)
        assertEquals(base + 8_010_000L, native.last().endUs)
    }

    @Test(expected = IllegalArgumentException::class)
    fun invalidPcmCannotBeAccepted() {
        RmsSpeechRegions.plan(floatArrayOf(Float.NaN), base, profile)
    }
}
