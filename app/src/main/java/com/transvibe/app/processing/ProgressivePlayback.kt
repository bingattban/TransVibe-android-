package com.transvibe.app.processing

/** Job-scoped published audio: a contiguous prefix plus independently verified intervals.
 * Advance only after the matching transcript and translations are persisted.
 * A missing speech window is not a subtitle cue; it must not block silence.
 */
data class ProgressivePlayback(
    val jobId: String,
    val readyThroughUs: Long = 0L,
    val hasCues: Boolean = false,
    val running: Boolean = true,
    val complete: Boolean = false,
    val verifiedIntervals: List<MediaTimeRange> = emptyList()
) {
    /** Called only with coverage validated against committed range receipts. */
    internal fun withVerifiedCoverage(coverage: SubtitleIntervalCoverage, containsCues: Boolean): ProgressivePlayback {
        if (!running) return this
        require(coverage.contiguousThroughUs >= readyThroughUs)
        return copy(readyThroughUs = coverage.contiguousThroughUs,
            hasCues = hasCues || containsCues,
            verifiedIntervals = coverage.ranges.filter { it.startUs > coverage.contiguousThroughUs })
    }

    internal fun readySpanAt(positionMs: Long): MediaTimeRange? {
        if (positionMs < 0L || positionMs > Long.MAX_VALUE / 1000L) return null
        // The exact final slider endpoint may be selected on a completed video.
        val positionUs = if (complete && readyThroughUs > 0L &&
            positionMs == readyThroughUs / 1000L)
            minOf(positionMs * 1000L, readyThroughUs - 1L) else positionMs * 1000L
        if (readyThroughUs > 0L && positionUs < readyThroughUs)
            return MediaTimeRange(0L, readyThroughUs)
        return verifiedIntervals.firstOrNull { it.contains(positionUs) }
    }

    internal fun coversRange(startUs: Long, endUs: Long): Boolean {
        if (startUs < 0L || endUs <= startUs) return false
        if (endUs <= readyThroughUs) return true
        return verifiedIntervals.any { startUs >= it.startUs && endUs <= it.endUs }
    }
    fun advance(endUs: Long, containsCues: Boolean): ProgressivePlayback =
        if (!running) this else copy(
            readyThroughUs = maxOf(readyThroughUs, endUs.coerceAtLeast(0L)),
            hasCues = hasCues || containsCues
        )

    fun finish(durationUs: Long): ProgressivePlayback =
        copy(readyThroughUs = maxOf(readyThroughUs, durationUs), running = false, complete = true,
            verifiedIntervals = emptyList())

    fun stop(): ProgressivePlayback = copy(running = false)

    fun canPlay(positionMs: Long): Boolean {
        if (!hasCues) return false
        val span = readySpanAt(positionMs) ?: return false
        return complete || positionMs < (span.endUs / 1000L - 250L).coerceAtLeast(0L)
    }

    companion object {
        const val FIRST_WINDOW_SAMPLES = 16_000 * 8

        // Keep startup windows short through an introductory silence or
        // delayed recognition. Never expand beyond the existing PCM budget.
        fun windowSamples(freshJob: Boolean, firstCueReady: Boolean, maxSamples: Int): Int {
            require(maxSamples > 0)
            return if (freshJob && !firstCueReady) minOf(FIRST_WINDOW_SAMPLES, maxSamples)
            else maxSamples
        }
    }
}
