package com.transvibe.app.processing

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** One shared processing operation at a time. Cancellation and resource
 * cleanup must finish before another caller enters, even across services. */
internal class ProcessingOperationGate {
    private val mutex = Mutex()

    suspend fun <T> run(block: suspend () -> T): T = mutex.withLock { block() }
}
