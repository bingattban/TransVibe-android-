package com.transvibe.app

import com.transvibe.app.asr.ModelProfiles
import com.transvibe.app.domain.MemoryBudgetPolicy
import com.transvibe.app.processing.*
import org.junit.Assert.*
import org.junit.Test

class ProcessingResourcePolicyTest {
    @Test fun neverIncreasesConfiguredThreadsOrChangesModelProfile() {
        val profile = ModelProfiles.WHISPER_TINY
        val plan = ProcessingResourcePolicy.plan(profile, false, ProcessingResourceSnapshot(8, 4000))
        assertEquals(profile.defaultThreads, plan.threads)
        assertEquals(2, plan.queueCapacity)
    }

    @Test fun reservesCpuForDecodeAndUiEvenOnSmallDevice() {
        val profile = ModelProfiles.WHISPER_TINY
        assertEquals(1, ProcessingResourcePolicy.plan(profile, false, ProcessingResourceSnapshot(1)).threads)
        assertEquals(1, ProcessingResourcePolicy.plan(profile, false, ProcessingResourceSnapshot(2)).threads)
    }

    @Test fun constrainedDeviceKeepsQueueAndWorkersSmall() {
        val profile = ModelProfiles.WHISPER_TINY
        for (snapshot in listOf(ProcessingResourceSnapshot(8, 500),
            ProcessingResourceSnapshot(8, 4000, lowMemory = true),
            ProcessingResourceSnapshot(8, 4000, thermalStatus = 3))) {
            val plan = ProcessingResourcePolicy.plan(profile, false, snapshot)
            assertTrue(plan.threads <= 2)
            assertEquals(1, plan.queueCapacity)
            assertTrue((plan.queueCapacity + 1) * ProcessingResourcePolicy.MAX_WINDOW_BYTES <= MemoryBudgetPolicy.MAX_QUEUED_PCM_BYTES)
        }
    }

    @Test fun cooldownIsBoundedAndNotAppliedToNormalThermals() {
        assertEquals(0L, ProcessingResourcePolicy.cooldownMillis(2))
        assertEquals(150L, ProcessingResourcePolicy.cooldownMillis(3))
        assertEquals(500L, ProcessingResourcePolicy.cooldownMillis(4))
        assertEquals(500L, ProcessingResourcePolicy.cooldownMillis(6))
    }
}
