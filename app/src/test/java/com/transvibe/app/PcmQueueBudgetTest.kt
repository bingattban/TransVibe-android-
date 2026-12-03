package com.transvibe.app

import com.transvibe.app.processing.PcmQueueBudget
import com.transvibe.app.processing.ProcessingResourcePolicy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test

class PcmQueueBudgetTest {
    @Test fun producerSuspendsUntilLeaseReleased() = runBlocking {
        withTimeout(5000L) {
            val budget = PcmQueueBudget(1)
            val first = budget.reserve(1000)
            val second = budget.reserve(2000)
            val entered = CompletableDeferred<Unit>()
            val third = async(start = CoroutineStart.UNDISPATCHED) {
                entered.complete(Unit)
                budget.reserve(3000)
            }
            entered.await()
            assertFalse(third.isCompleted)
            assertEquals(3000, budget.activeBytes)
            first.close()
            first.close()
            val thirdLease = third.await()
            assertEquals(5000, budget.activeBytes)
            second.close()
            thirdLease.close()
            assertEquals(0, budget.activeBytes)
            assertEquals(5000, budget.peakBytes)
        }
        Unit
    }

    @Test fun cancelledWaiterNeverLeaksPermit() = runBlocking {
        withTimeout(5000L) {
            val budget = PcmQueueBudget(1)
            val first = budget.reserve(1000)
            val second = budget.reserve(1000)
            val pending = async(start = CoroutineStart.UNDISPATCHED) { budget.reserve(1000) }
            assertFalse(pending.isCompleted)
            pending.cancelAndJoin()
            first.close()
            second.close()
            budget.reserve(1000).close()
            assertEquals(0, budget.activeBytes)
        }
        Unit
    }

    @Test fun oversizedSliceRejectedBeforeReservation() = runBlocking {
        val budget = PcmQueueBudget(2)
        assertTrue(runCatching { budget.reserve(ProcessingResourcePolicy.MAX_WINDOW_BYTES + 1) }.isFailure)
        assertEquals(0, budget.activeBytes)
    }
}
