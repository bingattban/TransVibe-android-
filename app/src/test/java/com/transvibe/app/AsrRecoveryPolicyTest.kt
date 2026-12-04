package com.transvibe.app

import com.transvibe.app.processing.AsrRecoveryPolicy
import org.junit.Assert.*
import org.junit.Test

class AsrRecoveryPolicyTest {
    @Test fun freshJobStartsAtZero() {
        assertEquals(0, AsrRecoveryPolicy.nextSourceIndex(null))
    }

    @Test fun resumedIndicesContinueAfterHighestSavedIdentityNotAudioTime() {
        assertEquals(401, AsrRecoveryPolicy.nextSourceIndex(400))
        assertEquals(1, AsrRecoveryPolicy.nextSourceIndex(0))
    }

    @Test fun exhaustedOrInvalidIndicesFailClosed() {
        for (value in listOf(-1, Int.MAX_VALUE)) {
            try {
                AsrRecoveryPolicy.nextSourceIndex(value)
                fail("Invalid index accepted")
            } catch (_: IllegalArgumentException) { }
        }
    }

    @Test fun checkpointIsBoundedByActualMediaDuration() {
        assertEquals(0L, AsrRecoveryPolicy.resumeCheckpoint(-10L, 100L))
        assertEquals(50L, AsrRecoveryPolicy.resumeCheckpoint(50L, 100L))
        assertEquals(100L, AsrRecoveryPolicy.resumeCheckpoint(150L, 100L))
        assertEquals(0L, AsrRecoveryPolicy.resumeCheckpoint(50L, -1L))
    }
}
