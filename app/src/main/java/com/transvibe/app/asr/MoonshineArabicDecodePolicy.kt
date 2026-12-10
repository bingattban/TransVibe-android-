package com.transvibe.app.asr

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Candidate workaround for Sherpa's Moonshine v2 decoder returning blank text
 * after a native failure. Blank audible input is ambiguous, not proven silence.
 * Retry at most once by bisecting a bounded window; never certify failed input.
 */
internal object MoonshineArabicDecodePolicy {
    const val MAX_CHUNK_MS = 8_000L
    private const val SAMPLE_RATE = 16_000
    private const val MAX_INPUT_SAMPLES = 15 * SAMPLE_RATE
    private const val MIN_RETRY_SAMPLES = 2 * SAMPLE_RATE

    data class Part(val firstSample: Int, val endSample: Int, val text: String)

    suspend fun decode(
        samples: FloatArray,
        sampleRateHz: Int,
        onRetry: (Int) -> Unit = {},
        recognize: (FloatArray) -> String
    ): List<Part> {
        require(sampleRateHz == SAMPLE_RATE && samples.isNotEmpty() &&
            samples.size <= MAX_INPUT_SAMPLES && samples.all { it.isFinite() }) {
            "ASR_MOONSHINE_AR_INVALID_PCM"
        }
        val result = mutableListOf<Part>()
        suspend fun decodePart(first: Int, end: Int, mayRetry: Boolean) {
            currentCoroutineContext().ensureActive()
            // Only exact digital silence is unambiguous here. No inferred
            // silence based on RMS or the native recognizer's blank result.
            if ((first until end).all { samples[it] == 0f }) return
            val input = if (first == 0 && end == samples.size) samples
                else samples.copyOfRange(first, end)
            val text = recognize(input).trim()
            currentCoroutineContext().ensureActive()
            if (text.isNotBlank()) {
                result.add(Part(first, end, text))
                return
            }
            if (mayRetry && end - first >= MIN_RETRY_SAMPLES) {
                onRetry(end - first)
                val mid = first + (end - first) / 2
                decodePart(first, mid, false)
                decodePart(mid, end, false)
            } else {
                // The caller receives no partial success; no checkpoint
                // or verified playback range can advance past this input.
                error("ASR_MOONSHINE_AR_EMPTY_RESULT: samples=${end - first}")
            }
        }
        val maxSamples = (MAX_CHUNK_MS * SAMPLE_RATE / 1000L).toInt()
        var first = 0
        while (first < samples.size) {
            val remaining = samples.size - first
            // Avoid a tiny audible tail (e.g. 8.01s -> 8s + 10ms).
            // Balance only when the last window would be under the retry minimum.
            // Keep every sample and the original time bounds.
            val end = if (remaining > maxSamples && remaining - maxSamples < MIN_RETRY_SAMPLES)
                first + remaining / 2 else minOf(samples.size, first + maxSamples)
            decodePart(first, end, true)
            first = end
        }
        return result
    }
}
