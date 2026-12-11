package com.transvibe.app.processing

import com.transvibe.app.domain.SpeechRegion
import com.transvibe.app.models.ModelCatalog

/** Keep real PCM between nearby VAD regions; no timestamp compression or invented audio.
 * Whisper has substantial per-call overhead on short clips; other engines are unchanged. */
internal object WhisperSpeechBatching {
    private const val MAX_GAP_US = 1_500_000L
    private const val SHORT_US = 4_000_000L

    private const val CLOSE_GAP_US = 500_000L

    private fun performanceCandidate(modelId: String): Boolean =
        modelId == ModelCatalog.WHISPER_BASE_ID || modelId == ModelCatalog.WHISPER_SMALL_ID

    fun group(modelId: String, regions: List<SpeechRegion>, maxChunkMs: Long,
              sourceLanguage: String = "auto"): List<SpeechRegion> {
        if (!modelId.startsWith("whisper-") || regions.size < 2) return regions
        val cap = minOf(maxChunkMs, 20_000L) * 1000L
        require(cap > 0L)
        // Candidate optimization only when the source language is explicit.
        // Retain the existing auto-language window policy and model decoding settings.
        val closeBatching = performanceCandidate(modelId) &&
            sourceLanguage.isNotBlank() && sourceLanguage != "auto" && sourceLanguage != "unknown"
        val grouped = mutableListOf<SpeechRegion>()
        for (region in regions) {
            val previous = grouped.lastOrNull()
            if (previous != null && region.startUs >= previous.startUs &&
                region.startUs - previous.endUs <= MAX_GAP_US &&
                maxOf(previous.endUs, region.endUs) - previous.startUs <= cap &&
                (previous.endUs - previous.startUs < SHORT_US ||
                    region.endUs - region.startUs < SHORT_US ||
                    (closeBatching && region.startUs - previous.endUs <= CLOSE_GAP_US))) {
                grouped[grouped.lastIndex] = SpeechRegion(previous.startUs,
                    maxOf(previous.endUs, region.endUs), minOf(previous.confidence, region.confidence))
            } else grouped.add(region)
        }
        return grouped
    }

    fun preprocessingVersion(modelId: String): Int = when {
        performanceCandidate(modelId) -> 4
        modelId.startsWith("whisper-") -> 3
        else -> 2
    }
}
