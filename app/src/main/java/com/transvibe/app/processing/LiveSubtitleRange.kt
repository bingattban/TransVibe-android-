package com.transvibe.app.processing

import com.transvibe.app.domain.SubtitleCue

/** Time-bounded, overlapping read window; never promotes unpublished audio. */
data class LiveSubtitleRange(val startUs: Long, val endUs: Long, val readStartUs: Long, val readEndUs: Long) {
    fun contains(positionMs: Long): Boolean =
        positionMs >= startUs / 1000L && positionMs <= endUs / 1000L

    companion object {
        const val MAX_ROWS = 1024
        private const val STEP_US = 60_000_000L
        private const val PAGE_US = 120_000_000L
        private const val CONTEXT_US = 30_000_000L

        fun forPosition(positionMs: Long, readyThroughUs: Long): LiveSubtitleRange? {
            if (readyThroughUs <= 0L) return null
            val positionUs = positionMs.coerceIn(0L, (readyThroughUs - 1L) / 1000L) * 1000L
            val start = positionUs / STEP_US * STEP_US
            return LiveSubtitleRange(start, minOf(start + PAGE_US, readyThroughUs),
                (start - CONTEXT_US).coerceAtLeast(0L), minOf(start + PAGE_US + CONTEXT_US, readyThroughUs))
        }
    }
}

internal fun findLiveCue(cues: List<SubtitleCue>, positionUs: Long): SubtitleCue? {
    // BoundaryReconciler emits sorted, non-overlapping cues.
    var low = 0
    var high = cues.lastIndex
    while (low <= high) {
        val mid = low + (high - low) / 2
        val cue = cues[mid]
        when {
            positionUs < cue.startUs -> high = mid - 1
            positionUs >= cue.endUs -> low = mid + 1
            else -> return cue
        }
    }
    return null
}
