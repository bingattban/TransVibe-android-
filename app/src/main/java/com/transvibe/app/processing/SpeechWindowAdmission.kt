package com.transvibe.app.processing

import com.transvibe.app.domain.SpeechRegion
import com.transvibe.app.media.PcmSignalMetrics
import com.transvibe.app.media.Timebase
import com.transvibe.app.media.VadWindowResult
import java.util.concurrent.atomic.AtomicLong

enum class SpeechAdmissionReason {
    DETECTED_SPEECH, SILENCE, VERIFIED_NATIVE_NO_SPEECH, RMS_RESCUE, QUIET_NATIVE_RESCUE
}

data class SpeechAdmission(val regions: List<SpeechRegion>, val reason: SpeechAdmissionReason)

/** A verified native negative can skip normal-level audio. Preserve the original
 * rescue for unavailable VAD and for quiet sustained signals. These are conservative
 * amplitude heuristics, not a music classifier or a guarantee of speech accuracy. */
object SpeechWindowAdmission {
    private const val QUIET_PEAK_MAX = 0.12f
    private const val QUIET_RMS_MAX = 0.025f

    fun plan(pcm: FloatArray, baseUs: Long, maxChunkMs: Long, result: VadWindowResult): SpeechAdmission {
        require(baseUs >= 0 && maxChunkMs > 0)
        val levels = PcmSignalMetrics.analyze(pcm)
        check(levels.valid) { "ASR_INVALID_PCM: decoded audio contains non-finite samples" }
        val endUs = baseUs + Timebase.samplesToMicros(pcm.size.toLong())
        val valid = result.regions.mapNotNull { region ->
            val start = region.startUs.coerceIn(baseUs, endUs)
            val end = region.endUs.coerceIn(baseUs, endUs)
            if (end <= start) null else SpeechRegion(start, end, region.confidence)
        }.sortedBy { it.startUs }
        if (valid.isNotEmpty()) return SpeechAdmission(valid, SpeechAdmissionReason.DETECTED_SPEECH)
        if (!EmptyTranscriptRecovery.isAudibleSpeechCandidate(pcm)) {
            return SpeechAdmission(emptyList(), SpeechAdmissionReason.SILENCE)
        }
        val quiet = levels.peak <= QUIET_PEAK_MAX && levels.rms <= QUIET_RMS_MAX
        if (result.verifiedNative && !quiet) {
            return SpeechAdmission(emptyList(), SpeechAdmissionReason.VERIFIED_NATIVE_NO_SPEECH)
        }
        // Split rescue by the selected model's own chunk limit; never substitute another ASR engine.
        val maxSamples = Timebase.microsToSamples(maxChunkMs * 1000L).coerceAtLeast(1600).toInt()
        val chunks = buildList {
            var start = 0
            while (start < pcm.size) {
                val end = minOf(start + maxSamples, pcm.size)
                add(SpeechRegion(baseUs + Timebase.samplesToMicros(start.toLong()),
                    baseUs + Timebase.samplesToMicros(end.toLong()), 0f))
                start = end
            }
        }
        return SpeechAdmission(chunks, if (result.verifiedNative) SpeechAdmissionReason.QUIET_NATIVE_RESCUE
            else SpeechAdmissionReason.RMS_RESCUE)
    }
}

/** Count input and dispatched PCM only; never record audio or transcript text.
 * Dispatched duration may include overlap; this is workload, not a speed claim. */
class SpeechAdmissionStats {
    private val inputSamples = AtomicLong()
    private val dispatchedSamples = AtomicLong()
    private val nativeWindows = AtomicLong()
    private val nativeSkippedWindows = AtomicLong()
    private val silentWindows = AtomicLong()
    private val rescueWindows = AtomicLong()
    private val plannedRegions = AtomicLong()
    private val groupedRegions = AtomicLong()

    fun recordWindow(samples: Int, native: Boolean, reason: SpeechAdmissionReason) {
        inputSamples.addAndGet(samples.toLong())
        if (native) nativeWindows.incrementAndGet()
        when (reason) {
            SpeechAdmissionReason.VERIFIED_NATIVE_NO_SPEECH -> nativeSkippedWindows.incrementAndGet()
            SpeechAdmissionReason.SILENCE -> silentWindows.incrementAndGet()
            SpeechAdmissionReason.RMS_RESCUE, SpeechAdmissionReason.QUIET_NATIVE_RESCUE -> rescueWindows.incrementAndGet()
            else -> Unit
        }
    }

    fun recordGrouping(before: Int, after: Int) {
        require(before >= 0 && after in 0..before)
        plannedRegions.addAndGet(before.toLong())
        groupedRegions.addAndGet(after.toLong())
    }

    fun recordDispatched(samples: Int) { dispatchedSamples.addAndGet(samples.toLong()) }

    fun summary(): String =
        "inputMs=" + Timebase.samplesToMicros(inputSamples.get()) / 1000L +
        " dispatchedMs=" + Timebase.samplesToMicros(dispatchedSamples.get()) / 1000L +
        " nativeWindows=" + nativeWindows.get() +
        " nativeSkippedWindows=" + nativeSkippedWindows.get() +
        " silentWindows=" + silentWindows.get() + " rescueWindows=" + rescueWindows.get() +
        " plannedRegions=" + plannedRegions.get() + " groupedRegions=" + groupedRegions.get()
}
