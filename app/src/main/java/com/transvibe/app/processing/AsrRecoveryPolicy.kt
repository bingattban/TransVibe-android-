package com.transvibe.app.processing

/** Source indices are identities, not media timestamps. Never reuse a persisted index. */
internal object AsrRecoveryPolicy {
    fun nextSourceIndex(maxSavedIndex: Int?): Int {
        if (maxSavedIndex == null) return 0
        require(maxSavedIndex in 0 until Int.MAX_VALUE) { "ASR_SOURCE_INDEX_EXHAUSTED" }
        return maxSavedIndex + 1
    }

    fun resumeCheckpoint(savedUs: Long, durationUs: Long): Long =
        savedUs.coerceIn(0L, durationUs.coerceAtLeast(0L))
}
