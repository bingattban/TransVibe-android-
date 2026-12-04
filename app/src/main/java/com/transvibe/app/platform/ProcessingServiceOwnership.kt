package com.transvibe.app.platform

/** Main-thread-only ownership of the service notification and wake lock.
 * Start IDs also include cancellation commands; only the current worker
 * may release shared resources and stop the latest accepted command. */
internal class ProcessingServiceOwnership {
    private var generation = 0L
    private var owner: Long? = null
    private var latestStartId = 0

    fun start(startId: Int): Long {
        generation++
        latestStartId = startId
        owner = generation
        return generation
    }

    fun noteCommand(startId: Int) {
        latestStartId = startId
    }

    fun finish(token: Long): Int? {
        if (owner != token) return null
        owner = null
        return latestStartId
    }

    fun invalidate() {
        owner = null
    }

    fun hasOwner(): Boolean = owner != null
}
