package com.transvibe.app

import com.transvibe.app.domain.SpeechRegion
import com.transvibe.app.media.VadWindowResult
import com.transvibe.app.processing.SpeechAdmissionReason
import com.transvibe.app.processing.SpeechWindowAdmission
import com.transvibe.app.processing.SpeechAdmissionStats
import org.junit.Assert.*
import org.junit.Test

class SpeechWindowAdmissionTest {
    private val nativeEmpty = VadWindowResult(emptyList(), true)
    private val rmsEmpty = VadWindowResult(emptyList(), false)
    // Synthetic signal levels test admission rules, not real speech/music quality.
    private fun signal(level: Float) = FloatArray(320_000) { if (it % 2 == 0) level else -level }

    @Test fun digitalSilenceNeverReachesAsr() {
        for (result in listOf(nativeEmpty, rmsEmpty)) {
            val admission = SpeechWindowAdmission.plan(signal(0f), 0, 15000, result)
            assertEquals(SpeechAdmissionReason.SILENCE, admission.reason)
            assertTrue(admission.regions.isEmpty())
        }
    }

    @Test fun successfulNativeNegativeDiffersFromUnavailableVad() {
        val normal = signal(0.2f)
        val skipped = SpeechWindowAdmission.plan(normal, 0, 15000, nativeEmpty)
        assertEquals(SpeechAdmissionReason.VERIFIED_NATIVE_NO_SPEECH, skipped.reason)
        assertTrue(skipped.regions.isEmpty())
        val rescue = SpeechWindowAdmission.plan(normal, 0, 15000, rmsEmpty)
        assertEquals(SpeechAdmissionReason.RMS_RESCUE, rescue.reason)
        assertEquals(2, rescue.regions.size)
        assertEquals(20_000_000L, rescue.regions.last().endUs)
    }

    @Test fun quietSustainedAudioRetainsBoundedRescueAndTimebase() {
        val base = 50_000_000L
        val decision = SpeechWindowAdmission.plan(signal(0.009f), base, 15000, nativeEmpty)
        assertEquals(SpeechAdmissionReason.QUIET_NATIVE_RESCUE, decision.reason)
        assertEquals(base, decision.regions.first().startUs)
        assertEquals(base + 20_000_000L, decision.regions.last().endUs)
        assertTrue(decision.regions.all { it.endUs - it.startUs <= 15_000_000L })
        assertTrue(decision.regions.zipWithNext().all { (a,b) -> a.endUs == b.startUs })
    }

    @Test fun detectedSpeechPreservesOriginalTimestampsAndClipsBounds() {
        val base = 5_000_000L
        val result = VadWindowResult(listOf(SpeechRegion(base - 1000, base + 400_000, 0.9f)), true)
        val decision = SpeechWindowAdmission.plan(signal(0.2f), base, 15000, result)
        assertEquals(SpeechAdmissionReason.DETECTED_SPEECH, decision.reason)
        assertEquals(base, decision.regions.single().startUs)
        assertEquals(base + 400_000, decision.regions.single().endUs)
    }

    @Test(expected = IllegalStateException::class)
    fun invalidPcmNeverSilentlySkipped() {
        SpeechWindowAdmission.plan(floatArrayOf(Float.NaN), 0, 15000, nativeEmpty)
    }

    @Test fun recordsActualDispatchedDurationWithoutText() {
        val stats = SpeechAdmissionStats()
        stats.recordWindow(320_000, true, SpeechAdmissionReason.VERIFIED_NATIVE_NO_SPEECH)
        stats.recordWindow(160_000, true, SpeechAdmissionReason.DETECTED_SPEECH)
        stats.recordGrouping(4, 2)
        stats.recordGrouping(3, 3)
        stats.recordDispatched(32_000)
        assertTrue(stats.summary().contains("plannedRegions=7 groupedRegions=5"))
        val line = stats.summary()
        assertTrue(line.contains("inputMs=30000"))
        assertTrue(line.contains("dispatchedMs=2000"))
        assertTrue(line.contains("nativeSkippedWindows=1"))
    }
}
