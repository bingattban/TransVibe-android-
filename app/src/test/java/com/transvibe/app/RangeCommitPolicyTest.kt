package com.transvibe.app

import com.transvibe.app.persistence.JobEntity
import com.transvibe.app.persistence.TranscriptSegmentEntity
import com.transvibe.app.persistence.TranslationEntity
import com.transvibe.app.processing.RangeCommitPolicy
import com.transvibe.app.translation.TranslationRoutingPolicy
import com.transvibe.app.translation.TranslationReusePolicy
import org.junit.Assert.*
import org.junit.Test

class RangeCommitPolicyTest {
    private val job = JobEntity("j", "uri", "title", "media", 100_000_000L,
        0, "model", "engine", "model", "sha", "ar", "ar", 1, 1,
        "RECOGNIZING", 12_000_000L, null, null, 0L, 0L, 8_000_000L)
    private val segment = TranscriptSegmentEntity("s", "j", 10, 0, 42_000_000L, 44_000_000L,
        "مرحبا", "ar", "engine", "model")
    private val route = TranslationRoutingPolicy.planRoute("ar", "ar")
    private val row = TranslationEntity("s", "j", "ar", "ar", null, segment.originalText,
        "NOT_REQUIRED", "NOT_REQUIRED", 0L, TranslationReusePolicy.fingerprint(job, segment, route))

    private fun reject(block: () -> Unit) {
        try { block(); fail("Invalid range accepted") } catch (_: IllegalArgumentException) {}
    }

    @Test fun validDistantRangeCreatesIndependentReceipt() {
        val receipt = RangeCommitPolicy.validate(job, 40_000_000L, 60_000_000L, 60_000_000L, listOf(segment), listOf(row))
        assertEquals(40_000_000L, receipt.startUs)
        assertEquals(60_000_000L, receipt.endUs)
        assertEquals(1, receipt.cueCount)
        assertEquals(8_000_000L, job.liveReadyThroughUs)
    }

    @Test fun provenSilenceCanHaveZeroRowsButPartialWorkCannot() {
        assertEquals(0, RangeCommitPolicy.validate(job, 40_000_000L, 60_000_000L, 60_000_000L, emptyList(), emptyList()).cueCount)
        reject { RangeCommitPolicy.validate(job, 40_000_000L, 60_000_000L, 59_000_000L, emptyList(), emptyList()) }
    }

    @Test fun wrongJobOrCrossingRangeRejected() {
        reject { RangeCommitPolicy.validate(job, 40_000_000L, 60_000_000L, 60_000_000L, listOf(segment.copy(jobId = "other")), listOf(row)) }
        reject { RangeCommitPolicy.validate(job, 40_000_000L, 60_000_000L, 60_000_000L, listOf(segment.copy(endUs = 61_000_000L)), listOf(row)) }
    }

    @Test fun missingOrStaleTranslationCannotCommit() {
        reject { RangeCommitPolicy.validate(job, 40_000_000L, 60_000_000L, 60_000_000L, listOf(segment), emptyList()) }
        reject { RangeCommitPolicy.validate(job, 40_000_000L, 60_000_000L, 60_000_000L, listOf(segment), listOf(row.copy(inputFingerprint = null))) }
    }

    @Test fun prefixOverlapAndOversizedRangeRejected() {
        reject { RangeCommitPolicy.validate(job, 0L, 10_000_000L, 10_000_000L, emptyList(), emptyList()) }
        reject { RangeCommitPolicy.validate(job, 40_000_000L, 61_000_000L, 61_000_000L, emptyList(), emptyList()) }
    }
}
