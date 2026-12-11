package com.transvibe.app.media

import com.transvibe.app.domain.SpeechRegion

/** Convert native sample ranges to bounded, non-overlapping original media timestamps. */
object SileroSpeechRegions {
    fun plan(
        spans: List<Pair<Long, Long>>, sampleCount: Int, baseUs: Long,
        paddingMs: Long, maxChunkMs: Long, minTailMs: Long = 0L
    ): List<SpeechRegion> {
        require(sampleCount >= 0 && baseUs >= 0 && paddingMs >= 0 && maxChunkMs > 0 && minTailMs >= 0)
        val limit = sampleCount.toLong()
        val padding = Timebase.microsToSamples(paddingMs * 1000L)
        val chunk = Timebase.microsToSamples(maxChunkMs * 1000L).coerceAtLeast(1)
        val minTail = Timebase.microsToSamples(minTailMs * 1000L).coerceAtMost(chunk / 2)
        val merged = mutableListOf<Pair<Long, Long>>()
        for ((rawStart, rawEnd) in spans.sortedBy { it.first }) {
            val start = rawStart.coerceIn(0L, limit)
            val end = rawEnd.coerceIn(0L, limit)
            if (end <= start) continue
            val paddedStart = (start - padding).coerceAtLeast(0)
            val paddedEnd = (end + padding).coerceAtMost(limit)
            val previous = merged.lastOrNull()
            if (previous != null && paddedStart <= previous.second) {
                merged[merged.lastIndex] = previous.first to maxOf(previous.second, paddedEnd)
            } else merged.add(paddedStart to paddedEnd)
        }
        return buildList {
            for ((start, end) in merged) {
                var cursor = start
                while (cursor < end) {
                    val remaining = end - cursor
                    val next = if (remaining > chunk && remaining - chunk < minTail)
                        cursor + remaining / 2 else minOf(cursor + chunk, end)
                    add(SpeechRegion(baseUs + Timebase.samplesToMicros(cursor),
                        baseUs + Timebase.samplesToMicros(next), 0.90f))
                    cursor = next
                }
            }
        }
    }
}
