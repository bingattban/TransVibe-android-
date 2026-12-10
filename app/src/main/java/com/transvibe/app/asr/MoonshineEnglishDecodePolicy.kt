package com.transvibe.app.asr

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Retain the full original window when successful. Retry blank non-silent
 * input at most once as two halves, with no partial-success checkpoint. */
internal object MoonshineEnglishDecodePolicy {
    data class Part(val firstSample: Int, val endSample: Int, val text: String)

    suspend fun decode(samples: FloatArray, sampleRateHz: Int,
                       onRetry: (Int) -> Unit = {}, recognize: (FloatArray) -> String): List<Part> {
        require(sampleRateHz == 16_000 && samples.size in 1..320_000 && samples.all { it.isFinite() }) {
            "ASR_MOONSHINE_EN_INVALID_PCM"
        }
        val parts = mutableListOf<Part>()
        suspend fun part(first: Int, end: Int, retry: Boolean) {
            currentCoroutineContext().ensureActive()
            if ((first until end).all { samples[it] == 0f }) return
            val input = if (first == 0 && end == samples.size) samples else samples.copyOfRange(first, end)
            val text = recognize(input).trim()
            currentCoroutineContext().ensureActive()
            if (text.isNotBlank()) {
                parts.add(Part(first, end, text))
            } else if (retry && end - first >= 32_000) {
                onRetry(end - first)
                val mid = first + (end - first) / 2
                part(first, mid, false)
                part(mid, end, false)
            } else error("ASR_MOONSHINE_EN_EMPTY_RESULT: samples=${end - first}")
        }
        part(0, samples.size, true)
        return parts
    }
}
