package com.transvibe.app.translation

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

/**
 * A successful empty inventory is different from an unavailable inventory.
 * Never convert errors or cancellation into evidence that models are absent.
 */
internal suspend fun readOfflinePackInventory(
    read: suspend () -> Set<String>
): Set<String>? = try {
    withTimeoutOrNull(10_000L) { read() }
} catch (ce: CancellationException) {
    throw ce
} catch (_: Exception) {
    null
}
