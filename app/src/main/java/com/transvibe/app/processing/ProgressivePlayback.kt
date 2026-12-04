package com.transvibe.app.processing

/** A job-scoped, contiguous prefix of successfully processed audio.
 * Advance only after the matching transcript and translations are persisted.
 * A missing speech window is not a subtitle cue; it must not block silence.
 */
data class ProgressivePlayback(
    val jobId: String,
    val readyThroughUs: Long = 0L,
    val hasCues: Boolean = false,
    val running: Boolean = true,
    val complete: Boolean = false
) {
    fun advance(endUs: Long, containsCues: Boolean): ProgressivePlayback =
        if (!running) this else copy(
            readyThroughUs = maxOf(readyThroughUs, endUs.coerceAtLeast(0L)),
            hasCues = hasCues || containsCues
        )

    fun finish(durationUs: Long): ProgressivePlayback =
        copy(readyThroughUs = maxOf(readyThroughUs, durationUs), running = false, complete = true)

    fun stop(): ProgressivePlayback = copy(running = false)

    fun canPlay(positionMs: Long): Boolean =
        hasCues && (complete || positionMs.coerceAtLeast(0L) < (readyThroughUs / 1000L - 250L).coerceAtLeast(0L))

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
