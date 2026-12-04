package com.transvibe.app

import com.transvibe.app.processing.ProcessingOperationGate
import com.transvibe.app.platform.ProcessingServiceOwnership
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.*
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class ProcessingOperationGateTest {
    @Test fun replacementWaitsForCancelledWorkerCleanup() = runTest {
        val gate = ProcessingOperationGate()
        val entered = CompletableDeferred<Unit>()
        val cleaning = CompletableDeferred<Unit>()
        val allowCleanup = CompletableDeferred<Unit>()
        val events = mutableListOf<String>()
        val old = launch {
            gate.run {
                try {
                    events += "old"
                    entered.complete(Unit)
                    awaitCancellation()
                } finally {
                    withContext(NonCancellable) {
                        cleaning.complete(Unit)
                        allowCleanup.await()
                        events += "cleaned"
                    }
                }
            }
        }
        entered.await()
        old.cancel()
        cleaning.await()
        val replacement = launch { gate.run { events += "replacement" } }
        runCurrent()
        assertEquals(listOf("old"), events)
        allowCleanup.complete(Unit)
        old.join()
        replacement.join()
        assertEquals(listOf("old", "cleaned", "replacement"), events)
    }

    @Test fun cancellationWhileWaitingNeverRunsWorkOrLeaksGate() = runTest {
        val gate = ProcessingOperationGate()
        val hold = CompletableDeferred<Unit>()
        val first = launch { gate.run { hold.await() } }
        runCurrent()
        var ran = false
        val waiting = launch { gate.run { ran = true } }
        runCurrent()
        waiting.cancelAndJoin()
        hold.complete(Unit)
        first.join()
        assertFalse(ran)
        assertEquals(42, gate.run { 42 })
    }

    @Test fun failureDoesNotLeakGate() = runTest {
        val gate = ProcessingOperationGate()
        assertTrue(runCatching { gate.run { error("failure") } }.isFailure)
        assertEquals("next", gate.run { "next" })
    }

    @Test fun staleWorkerCannotReleaseReplacementResources() {
        val ownership = ProcessingServiceOwnership()
        val old = ownership.start(1)
        val replacement = ownership.start(2)
        assertNull(ownership.finish(old))
        assertTrue(ownership.hasOwner())
        assertEquals(2, ownership.finish(replacement))
        assertFalse(ownership.hasOwner())
        assertNull(ownership.finish(replacement))
    }

    @Test fun cancellationCommandUpdatesStopIdWithoutRevokingOwner() {
        val ownership = ProcessingServiceOwnership()
        val token = ownership.start(3)
        ownership.noteCommand(4)
        assertEquals(4, ownership.finish(token))
    }

    @Test fun timeoutInvalidatesOldWorkerButNotFutureOwner() {
        val ownership = ProcessingServiceOwnership()
        val old = ownership.start(1)
        ownership.invalidate()
        assertNull(ownership.finish(old))
        val next = ownership.start(2)
        assertNull(ownership.finish(old))
        assertEquals(2, ownership.finish(next))
    }
}
