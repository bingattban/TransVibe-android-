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
            return withinSpan(positionUs, MediaTimeRange(0L, readyThroughUs))
        }

        /** Restrict the display page AND reconciliation context to one proven interval. */
        fun forCoverage(positionMs: Long, coverage: ProgressivePlayback): LiveSubtitleRange? {
            val span = coverage.readySpanAt(positionMs) ?: return null
            val positionUs = (positionMs * 1000L).coerceIn(span.startUs, span.endUs - 1L)
            return withinSpan(positionUs, span)
        }

        private fun withinSpan(positionUs: Long, span: MediaTimeRange): LiveSubtitleRange {
            val start = maxOf(span.startUs, positionUs / STEP_US * STEP_US)
            val end = start + minOf(PAGE_US, span.endUs - start)
            return LiveSubtitleRange(start, end,
                maxOf(span.startUs, start - CONTEXT_US),
                end + minOf(CONTEXT_US, span.endUs - end))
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
