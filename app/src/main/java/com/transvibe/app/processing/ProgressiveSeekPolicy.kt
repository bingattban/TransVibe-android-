package com.transvibe.app.processing

/** Playback-only policy. Never jumps the ASR checkpoint or advertises missing subtitles. */
internal object ProgressiveSeekPolicy {
    const val RESUME_AHEAD_MS = 3_000L

    fun clamp(positionMs: Long, durationMs: Long): Long =
        positionMs.coerceIn(0L, durationMs.coerceAtLeast(0L))

    fun aheadMs(coverage: ProgressivePlayback?, positionMs: Long): Long =
        ((coverage?.readyThroughUs ?: 0L) / 1000L - positionMs.coerceAtLeast(0L)).coerceAtLeast(0L)

    fun canSeek(coverage: ProgressivePlayback?, positionMs: Long): Boolean =
        coverage?.canPlay(positionMs) == true

    fun canResume(coverage: ProgressivePlayback?, positionMs: Long, durationMs: Long): Boolean {
        if (coverage == null || !coverage.canPlay(positionMs)) return false
        // A short remaining tail must not deadlock waiting for a full buffer.
        val needed = minOf(RESUME_AHEAD_MS, (durationMs - positionMs).coerceAtLeast(0L))
        return coverage.complete || aheadMs(coverage, positionMs) >= needed
    }
}
