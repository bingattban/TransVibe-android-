package com.transvibe.app.processing

/** Job-local, single-consumer pacing. Never changes model quality or native threads.
 * Escalate immediately; require three cool observations before reducing pacing.
 * Delays are bounded and cancellation is owned by the caller. */
internal class AdaptiveThermalPacer {
    private var level = 0
    private var coolObservations = 0

    fun nextDelayMillis(snapshot: ProcessingResourceSnapshot): Long {
        val observed = when {
            snapshot.thermalStatus >= 4 -> 3
            snapshot.thermalStatus >= 3 -> 2
            snapshot.lowMemory || (snapshot.availableRamMb?.let { it < 512L } == true) -> 1
            else -> 0
        }
        when {
            observed >= level -> {
                level = observed
                coolObservations = 0
            }
            ++coolObservations >= 3 -> {
                level = observed
                coolObservations = 0
            }
        }
        return when (level) {
            3 -> 1000L
            2 -> 300L
            1 -> 150L
            else -> 0L
        }
    }
}
