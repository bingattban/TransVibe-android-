package com.transvibe.app.media

import com.transvibe.app.domain.ModelProfile
import com.transvibe.app.domain.SpeechRegion
import kotlin.math.sqrt

/** Energy-based fallback, not a speech classifier. Preserve threshold and
 * minimum padded duration, merge padding overlaps, and avoid tiny split tails. */
internal object RmsSpeechRegions {
    fun plan(samples: FloatArray, baseUs: Long, profile: ModelProfile): List<SpeechRegion> {
        require(baseUs >= 0L && profile.maxChunkDurationMs > 0L)
        if (samples.isEmpty()) return emptyList()
        val frameSamples = 480
        val silenceFrames = (profile.vadSilenceMs / 30L).toInt().coerceAtLeast(1)
        val padding = Timebase.microsToSamples(profile.vadPaddingMs * 1000L)
        val minimum = Timebase.microsToSamples(profile.vadMinSpeechMs * 1000L)
        val threshold = 0.012f * (profile.vadThreshold / 0.5f).coerceIn(0.4f, 1.8f)
        val spans = mutableListOf<Pair<Long, Long>>()
        var start = -1L
        var lastSpeech = 0L
        var silent = 0
        fun finish() {
            if (start < 0L) return
            val paddedStart = (start - padding).coerceAtLeast(0L)
            val paddedEnd = (lastSpeech + padding).coerceAtMost(samples.size.toLong())
            if (paddedEnd - paddedStart >= minimum) spans.add(start to lastSpeech)
            start = -1L
            silent = 0
        }
        var offset = 0
        while (offset < samples.size) {
            val end = minOf(offset + frameSamples, samples.size)
            var squares = 0.0
            for (i in offset until end) {
                val value = samples[i]
                require(value.isFinite()) { "ASR_INVALID_PCM" }
                squares += value.toDouble() * value
            }
            val rms = sqrt(squares / (end - offset)).toFloat()
            if (rms >= threshold) {
                if (start < 0L) start = offset.toLong()
                lastSpeech = end.toLong()
                silent = 0
            } else if (start >= 0L && ++silent >= silenceFrames) {
                finish()
            }
            offset = end
        }
        finish()
        return SileroSpeechRegions.plan(spans, samples.size, baseUs,
            profile.vadPaddingMs, profile.maxChunkDurationMs, minTailMs = 500L)
            .map { it.copy(confidence = 0.80f) }
    }
}
