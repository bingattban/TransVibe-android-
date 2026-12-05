package com.transvibe.app.processing

/** Playback-only policy. Never jumps the ASR checkpoint or advertises missing subtitles. */
internal object ProgressiveSeekPolicy {
    const val RESUME_AHEAD_MS = 3_000L

    fun clamp(positionMs: Long, durationMs: Long): Long =
        positionMs.coerceIn(0L, durationMs.coerceAtLeast(0L))

    fun aheadMs(coverage: ProgressivePlayback?, positionMs: Long): Long =
        ((coverage?.readySpanAt(positionMs)?.endUs ?: 0L) / 1000L - positionMs.coerceAtLeast(0L)).coerceAtLeast(0L)

    fun canSeek(coverage: ProgressivePlayback?, positionMs: Long): Boolean =
        coverage?.canPlay(positionMs) == true

    /** A page loaded earlier is not authority to play after a job changes or its coverage is reset. */
    fun canUsePage(published: ProgressivePlayback?, loaded: ProgressivePlayback?,
                   range: LiveSubtitleRange?, positionMs: Long): Boolean =
        published != null && loaded != null && published.jobId == loaded.jobId &&
            published.canPlay(positionMs) && loaded.canPlay(positionMs) &&
            range?.contains(positionMs) == true &&
            published.coversRange(range.readStartUs, range.readEndUs)

    /** A stopped attempt cannot extend its prefix. A completed one may still load another page. */
    fun cannotReach(published: ProgressivePlayback?, positionMs: Long): Boolean =
        published == null || (!published.running && !published.canPlay(positionMs))

    fun canResume(coverage: ProgressivePlayback?, positionMs: Long, durationMs: Long): Boolean {
        if (coverage == null || !coverage.canPlay(positionMs)) return false
        // A short remaining tail must not deadlock waiting for a full buffer.
        val needed = minOf(RESUME_AHEAD_MS, (durationMs - positionMs).coerceAtLeast(0L))
        return coverage.complete || !coverage.running || aheadMs(coverage, positionMs) >= needed
    }
}
