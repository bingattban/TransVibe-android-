package com.transvibe.app.asr

/** Native offsets are milliseconds relative to the actual input audio, not the video.
 * Clip partial intersections, and reject empty/reversed/outside intervals.
 * Clamp before multiplication to avoid overflow from corrupt native offsets. */
internal object WhisperTimestampBounds {
    fun clip(chunkStartUs: Long, chunkEndUs: Long, startMs: Long, endMs: Long): Pair<Long, Long>? {
        if (chunkStartUs < 0L || chunkEndUs <= chunkStartUs || endMs <= startMs) return null
        val durationUs = chunkEndUs - chunkStartUs
        fun offset(ms: Long): Long = when {
            ms <= 0L -> 0L
            ms > durationUs / 1000L -> durationUs
            else -> ms * 1000L
        }
        val start = offset(startMs)
        val end = offset(endMs)
        if (end <= start) return null
        return (chunkStartUs + start) to (chunkStartUs + end)
    }
}
