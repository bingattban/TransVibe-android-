package com.transvibe.app

import com.transvibe.app.processing.RecoverableCheckpoint
import com.transvibe.app.processing.preserveCancellation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class RecoverableCheckpointTest {
    @Test fun writesBoundedOrderedBatchesAndFinalTail() = runTest {
        val writes = mutableListOf<List<Int>>()
        val checkpoint = RecoverableCheckpoint<Int>(16) { writes.add(it) }
        repeat(35) { checkpoint.append(it) }
        assertEquals(3, checkpoint.pendingCount)
        assertEquals(listOf(16, 16), writes.map { it.size })
        checkpoint.flush()
        checkpoint.flush()
        assertEquals(listOf(16, 16, 3), writes.map { it.size })
        assertEquals((0 until 35).toList(), writes.flatten())
        assertEquals(0, checkpoint.pendingCount)
    }

    @Test fun failedWriteRetainsRowsForIdempotentRetry() = runTest {
        var fail = true
        val saved = mutableMapOf<Int, Int>()
        val checkpoint = RecoverableCheckpoint<Int>(2) { rows ->
            rows.forEach { saved[it] = it }
            if (fail) error("ambiguous commit")
        }
        checkpoint.append(1)
        assertTrue(runCatching { checkpoint.append(2) }.isFailure)
        assertEquals(2, checkpoint.pendingCount)
        fail = false
        checkpoint.flush()
        assertEquals(mapOf(1 to 1, 2 to 2), saved)
        assertEquals(0, checkpoint.pendingCount)
    }

    @Test fun cancelledJobFlushesTailAndDoesNotContinueProcessing() = runTest {
        val saved = mutableListOf<Int>()
        val started = CompletableDeferred<Unit>()
        val checkpoint = RecoverableCheckpoint<Int>(16) { rows ->
            delay(10)
            saved.addAll(rows)
        }
        var continued = false
        val job = launch {
            try {
                checkpoint.append(1)
                checkpoint.append(2)
                started.complete(Unit)
                awaitCancellation()
            } catch (ce: CancellationException) {
                preserveCancellation(ce) { checkpoint.flush() }
            }
            @Suppress("UNREACHABLE_CODE")
            continued = true
        }
        started.await()
        job.cancelAndJoin()
        assertTrue(job.isCancelled)
        assertEquals(listOf(1, 2), saved)
        assertFalse(continued)
    }

    @Test fun cancellationDuringBatchWriteRetainsBatchForCleanup() = runTest {
        val started = CompletableDeferred<Unit>()
        val saved = mutableMapOf<Int, Int>()
        var attempts = 0
        val checkpoint = RecoverableCheckpoint<Int>(2) { rows ->
            attempts++
            rows.forEach { saved[it] = it }
            if (attempts == 1) {
                started.complete(Unit)
                awaitCancellation()
            }
        }
        val job = launch {
            try {
                checkpoint.append(1)
                checkpoint.append(2)
            } catch (ce: CancellationException) {
                preserveCancellation(ce) { checkpoint.flush() }
            }
        }
        started.await()
        job.cancelAndJoin()
        assertEquals(2, attempts)
        assertEquals(mapOf(1 to 1, 2 to 2), saved)
        assertEquals(0, checkpoint.pendingCount)
    }

    @Test fun cleanupFailureCannotReplaceCancellation() = runTest {
        val cancellation = CancellationException("original")
        var reported = false
        try {
            preserveCancellation(cancellation, { reported = true }) { error("write failed") }
        } catch (actual: CancellationException) {
            assertSame(cancellation, actual)
            assertEquals("write failed", actual.suppressed.single().message)
        }
        assertTrue(reported)
    }
}
