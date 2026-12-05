package com.transvibe.app

import com.transvibe.app.translation.readOfflinePackInventory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class OfflinePackInventoryTest {
    @Test fun confirmedEmptyAndUnavailableAreDistinct() = runTest {
        assertEquals(emptySet<String>(), readOfflinePackInventory { emptySet() })
        assertNull(readOfflinePackInventory { error("inventory unavailable") })
    }

    @Test fun installedCodesAreReturnedUnchanged() = runTest {
        assertEquals(setOf("en", "ar"), readOfflinePackInventory { setOf("en", "ar") })
    }

    @Test fun inventoryReadHasBoundedWait() = runTest {
        assertNull(readOfflinePackInventory { delay(60_000L); setOf("ar") })
    }

    @Test fun cancellationPropagates() = runTest {
        try {
            readOfflinePackInventory { throw CancellationException("cancel") }
            fail("Cancellation swallowed")
        } catch (_: CancellationException) {}
    }
}
