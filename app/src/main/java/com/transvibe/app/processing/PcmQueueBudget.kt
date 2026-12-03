package com.transvibe.app.processing

import com.transvibe.app.domain.MemoryBudgetPolicy
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.sync.Semaphore

/** Count all admitted PCM slices, including the active consumer and pending sender.
 * A permit is reserved before copying PCM, so a stalled producer cannot allocate
 * another unaccounted slice. No polling or blocking thread sleeps. */
class PcmQueueBudget(queueCapacity: Int) {
    private val slots = queueCapacity + 1
    init {
        require(queueCapacity in 1..MemoryBudgetPolicy.DEFAULT_CHANNEL_CAPACITY)
        check(slots * ProcessingResourcePolicy.MAX_WINDOW_BYTES <= MemoryBudgetPolicy.MAX_QUEUED_PCM_BYTES)
    }
    private val semaphore = Semaphore(slots)
    private val bytes = AtomicInteger(0)
    private val peak = AtomicInteger(0)
    val activeBytes: Int get() = bytes.get()
    val peakBytes: Int get() = peak.get()

    suspend fun reserve(byteSize: Int): Lease {
        require(byteSize in 1..ProcessingResourcePolicy.MAX_WINDOW_BYTES)
        semaphore.acquire()
        val current = bytes.addAndGet(byteSize)
        peak.getAndUpdate { maxOf(it, current) }
        return Lease {
            bytes.addAndGet(-byteSize)
            semaphore.release()
        }
    }

    class Lease internal constructor(private val release: () -> Unit) : AutoCloseable {
        private val closed = AtomicBoolean(false)
        override fun close() {
            if (closed.compareAndSet(false, true)) release()
        }
    }
}
