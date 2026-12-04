package com.transvibe.app.processing

/** A transient hint, never a checkpoint or evidence that an interval was translated. */
internal data class PlaybackDemand(val jobId: String, val positionMs: Long)

internal object PlaybackDemandPolicy {
    private const val NEAR_FRONTIER_MS = 30_000L
    const val POSITION_BUCKET_MS = 2_000L

    fun bucket(positionMs: Long): Long =
        positionMs.coerceAtLeast(0L) / POSITION_BUCKET_MS * POSITION_BUCKET_MS

    /** Shorter windows reduce publication granularity near a waiting viewer.
     * Far-ahead requests do not force thousands of tiny windows or skip audio.
     * The selected model and PCM cap remain unchanged. */
    fun windowSamples(baseSamples: Int, coverage: ProgressivePlayback?, demand: PlaybackDemand?): Int {
        require(baseSamples > 0)
        if (coverage == null || demand == null || !coverage.running || coverage.complete ||
            !coverage.hasCues || coverage.jobId != demand.jobId || demand.positionMs < 0L) return baseSamples
        val readyMs = coverage.readyThroughUs.coerceAtLeast(0L) / 1000L
        val distance = if (demand.positionMs >= readyMs) demand.positionMs - readyMs
                       else readyMs - demand.positionMs
        return if (distance <= NEAR_FRONTIER_MS)
            minOf(baseSamples, ProgressivePlayback.FIRST_WINDOW_SAMPLES)
        else baseSamples
    }
}
