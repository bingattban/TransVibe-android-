package com.transvibe.app.processing

import com.transvibe.app.domain.MemoryBudgetPolicy
import com.transvibe.app.domain.ModelProfile

data class ProcessingResourceSnapshot(
    val availableProcessors: Int,
    val availableRamMb: Long? = null,
    val lowMemory: Boolean = false,
    val thermalStatus: Int = 0
)

data class ProcessingResourcePlan(val threads: Int, val queueCapacity: Int)

/** Conservative runtime caps, not a new frozen model profile or a performance claim.
 * Never increase a configured thread count or change chunk/decoding quality settings. */
object ProcessingResourcePolicy {
    const val MAX_WINDOW_SAMPLES = 16_000 * 20
    const val MAX_WINDOW_BYTES = MAX_WINDOW_SAMPLES * 4
    private const val SEVERE = 3
    private const val CRITICAL = 4

    fun plan(profile: ModelProfile, highMemory: Boolean, device: ProcessingResourceSnapshot): ProcessingResourcePlan {
        val cores = device.availableProcessors.coerceAtLeast(1)
        // Leave one processor available for decode, VAD and UI if possible.
        val cpuLimit = (cores - 1).coerceAtLeast(1)
        val constrained = highMemory || device.lowMemory ||
            (device.availableRamMb != null && device.availableRamMb < 1024L) ||
            device.thermalStatus >= SEVERE
        val limit = if (constrained) minOf(cpuLimit, 2) else cpuLimit
        val threads = minOf(profile.defaultThreads, profile.maxThreads, limit).coerceAtLeast(1)
        val queue = if (constrained || cores <= 2) 1 else MemoryBudgetPolicy.DEFAULT_CHANNEL_CAPACITY
        check((queue + 1) * MAX_WINDOW_BYTES <= MemoryBudgetPolicy.MAX_QUEUED_PCM_BYTES)
        return ProcessingResourcePlan(threads, queue)
    }

    /** Android thermal status constants: no delay at NONE/LIGHT/MODERATE.
     * At severe/critical, yield between chunks; no claim of mid-inference cooling. */
    fun cooldownMillis(thermalStatus: Int): Long = when {
        thermalStatus >= CRITICAL -> 500L
        thermalStatus >= SEVERE -> 150L
        else -> 0L
    }
}
