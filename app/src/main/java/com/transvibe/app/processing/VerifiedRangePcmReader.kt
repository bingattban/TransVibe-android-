package com.transvibe.app.processing

import android.net.Uri
import com.transvibe.app.diagnostics.ProcessingPerformance
import com.transvibe.app.diagnostics.PerformanceStage
import com.transvibe.app.domain.DecodedAudioFrame
import com.transvibe.app.media.AudioResampler
import com.transvibe.app.media.MediaCodecAudioDecoder
import com.transvibe.app.media.Timebase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.withContext
import kotlin.math.abs

/** Validated decoded audio, not a proof of ASR, translation or persistence. */
internal class VerifiedRangePcm internal constructor(
    val range: MediaTimeRange,
    val firstSampleUs: Long,
    val samples16k: FloatArray
)

/** Bounded, single-range reader. It never publishes coverage or advances a job. */
internal object VerifiedRangePcmReader {
    private const val MAX_INPUT_SHORTS_PER_FRAME = 262_144

    suspend fun read(decoder: MediaCodecAudioDecoder, uri: Uri, trackIndex: Int,
                     range: MediaTimeRange, telemetry: ProcessingPerformance? = null): VerifiedRangePcm {
        val frames = if (telemetry == null) decoder.streamDecodedRange(uri, trackIndex, range.startUs, range.endUs)
        else decoder.streamDecodedRange(uri, trackIndex, range.startUs, range.endUs) { ms ->
            telemetry.recordElapsed(PerformanceStage.RANGE_DECODE, ms)
        }
        return readFrames(range, frames, telemetry)
    }

    // Keep the source sample clock separate from the resampled 16k clock.
    // Tolerate one source sample of boundary rounding plus 2 microseconds;
    // larger gaps, overlaps, format switches and incomplete EOF are rejected.
    suspend fun readFrames(range: MediaTimeRange, frames: Flow<DecodedAudioFrame>,
                           telemetry: ProcessingPerformance? = null): VerifiedRangePcm =
        withContext(Dispatchers.Default) {
            val durationUs = range.endUs - range.startUs
            require(durationUs <= PriorityRangeScheduler.MAX_RANGE_US)
            val pcm = FloatArray(ProcessingResourcePolicy.MAX_WINDOW_SAMPLES)
            val resampler = AudioResampler()
            var used = 0
            var rate = 0
            var channels = 0
            var firstUs = -1L
            var previousStartUs = -1L
            var previousEndUs = -1L
            var sourceFrames = 0L
            var toleranceUs = 0L

            frames.buffer(0).collect { frame ->
                currentCoroutineContext().ensureActive()
                require(frame.sampleRateHz in 8_000..192_000 && frame.channelCount in 1..8) {
                    "RANGE_PCM_FORMAT"
                }
                require(frame.pcm16.isNotEmpty() &&
                    frame.pcm16.size <= MAX_INPUT_SHORTS_PER_FRAME &&
                    frame.pcm16.size % frame.channelCount == 0) { "RANGE_PCM_FRAME_INVALID" }
                // Range clipping should already have excluded outside samples.
                require(frame.ptsUs >= 0L && frame.ptsUs >= range.startUs &&
                    frame.ptsUs < range.endUs) { "RANGE_PCM_OUTSIDE" }
                if (rate == 0) {
                    rate = frame.sampleRateHz
                    channels = frame.channelCount
                    toleranceUs = (1_000_000L + rate - 1L) / rate + 2L
                    firstUs = frame.ptsUs
                    require(firstUs - range.startUs <= toleranceUs) { "RANGE_PCM_MISSING_START" }
                }
                require(frame.sampleRateHz == rate && frame.channelCount == channels) {
                    "RANGE_PCM_FORMAT_CHANGED"
                }
                val sampleCount = frame.pcm16.size / channels
                val sampleDurationUs = Timebase.samplesToMicros(sampleCount.toLong(), rate.toLong())
                val expectedUs = firstUs + Timebase.samplesToMicros(sourceFrames, rate.toLong())
                if (previousStartUs >= 0L) {
                    require(frame.ptsUs > previousStartUs &&
                        abs(frame.ptsUs - previousEndUs) <= toleranceUs &&
                        abs(frame.ptsUs - expectedUs) <= toleranceUs) { "RANGE_PCM_DISCONTINUITY" }
                }
                require(sampleDurationUs <= range.endUs - frame.ptsUs + toleranceUs) {
                    "RANGE_PCM_EXCESS_TAIL"
                }
                previousStartUs = frame.ptsUs
                previousEndUs = frame.ptsUs + sampleDurationUs
                sourceFrames += sampleCount.toLong()
                require(Timebase.samplesToMicros(sourceFrames, rate.toLong()) <= durationUs + toleranceUs) {
                    "RANGE_PCM_EXCESS_SAMPLES"
                }
                val mono = if (telemetry == null) resampler.resampleToMono16kFloat(frame.pcm16, rate, channels)
                    else telemetry.measure(PerformanceStage.RANGE_RESAMPLE) {
                        resampler.resampleToMono16kFloat(frame.pcm16, rate, channels)
                    }
                require(mono.size <= pcm.size - used && mono.all { it.isFinite() }) {
                    "RANGE_PCM_BUDGET"
                }
                mono.copyInto(pcm, used)
                used += mono.size
            }

            currentCoroutineContext().ensureActive()
            require(rate > 0 && used > 0) { "RANGE_PCM_EMPTY" }
            val sourceEndUs = firstUs + Timebase.samplesToMicros(sourceFrames, rate.toLong())
            require(abs(sourceEndUs - range.endUs) <= toleranceUs &&
                abs(previousEndUs - range.endUs) <= toleranceUs) { "RANGE_PCM_INCOMPLETE" }
            val monoDurationUs = Timebase.samplesToMicros(used.toLong())
            require(abs(monoDurationUs - (sourceEndUs - firstUs)) <=
                toleranceUs + 2L * 1_000_000L / Timebase.TARGET_SAMPLE_RATE_HZ) {
                "RANGE_PCM_RESAMPLE_DURATION"
            }
            VerifiedRangePcm(range, firstUs, pcm.copyOf(used))
        }
}
