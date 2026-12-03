package com.transvibe.app.processing

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** Sequential, bounded write-behind for completed rows. A failed or cancelled
 * write leaves its batch intact for an idempotent retry by the caller. */
internal class RecoverableCheckpoint<T>(
    private val batchSize: Int,
    private val write: suspend (List<T>) -> Unit
) {
    init { require(batchSize > 0) }
    private val pending = ArrayList<T>(batchSize)
    val pendingCount: Int get() = pending.size

    suspend fun append(row: T) {
        check(pending.size < batchSize) { "Flush pending checkpoint before adding more rows" }
        pending.add(row)
        if (pending.size == batchSize) flush()
    }

    suspend fun flush() {
        if (pending.isEmpty()) return
        write(pending.toList())
        pending.clear()
    }
}

/** Persist already-computed results even when the parent job is cancelled.
 * Never resume inference or swallow the original cancellation. */
internal suspend fun preserveCancellation(
    cancellation: CancellationException,
    onPersistenceFailure: () -> Unit = {},
    persist: suspend () -> Unit
): Nothing {
    try {
        withContext(NonCancellable) { persist() }
    } catch (failure: Throwable) {
        if (failure !== cancellation) cancellation.addSuppressed(failure)
        runCatching { onPersistenceFailure() }
    }
    throw cancellation
}
