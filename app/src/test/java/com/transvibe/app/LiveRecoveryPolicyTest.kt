package com.transvibe.app

import com.transvibe.app.persistence.JobEntity
import com.transvibe.app.persistence.TranscriptSegmentEntity
import com.transvibe.app.persistence.TranslationEntity
import com.transvibe.app.processing.LiveRecoveryPolicy
import com.transvibe.app.translation.TranslationReusePolicy
import com.transvibe.app.translation.TranslationRoutingPolicy
import org.junit.Assert.*
import org.junit.Test

class LiveRecoveryPolicyTest {
    private val job = JobEntity("j", "uri", "title", "media", 20_000_000L,
        0, "model", "engine", "model", "sha", "ar", "ar", 1, 1,
        "INTERRUPTED_RECOVERABLE", 12_000_000L, null, null, 0L, 0L, 8_000_000L)
    private val segment = TranscriptSegmentEntity("s", "j", 0, 0, 0L, 4_000_000L,
        "مرحبا", "ar", "engine", "model")
    private val route = TranslationRoutingPolicy.planRoute("ar", "ar")
    private val row = TranslationEntity("s", "j", "ar", "ar", null, segment.originalText,
        "NOT_REQUIRED", "NOT_REQUIRED", 0L, TranslationReusePolicy.fingerprint(job, segment, route))

    @Test fun restoresOnlyPublishedPrefixEvenWhenAsrIsAhead() {
        val future = segment.copy(segmentId = "future", startUs = 9_000_000L, endUs = 11_000_000L)
        val result = LiveRecoveryPolicy.restore(job, "ar", job.durationUs, listOf(segment, future), listOf(row))!!
        assertEquals(8_000_000L, result.readyThroughUs)
        assertTrue(result.canPlay(1000))
        assertFalse(result.canPlay(9000))
    }

    @Test fun oldJobsAndChangedTargetNeverClaimLiveCoverage() {
        assertNull(LiveRecoveryPolicy.restore(job.copy(liveReadyThroughUs = null), "ar", job.durationUs, listOf(segment), listOf(row)))
        assertNull(LiveRecoveryPolicy.restore(job, "en", job.durationUs, listOf(segment), listOf(row)))
    }

    @Test fun missingOrInvalidTranslationFailsClosed() {
        assertNull(LiveRecoveryPolicy.restore(job, "ar", job.durationUs, listOf(segment), emptyList()))
        assertNull(LiveRecoveryPolicy.restore(job, "ar", job.durationUs, listOf(segment), listOf(row.copy(inputFingerprint = null))))
        assertNull(LiveRecoveryPolicy.restore(job, "ar", job.durationUs, listOf(segment.copy(originalText = "changed")), listOf(row)))
    }

    @Test fun crossingBoundaryAndOutOfRangeWatermarksAreRejected() {
        assertNull(LiveRecoveryPolicy.restore(job, "ar", job.durationUs, listOf(segment.copy(endUs = 9_000_000L)), listOf(row)))
        assertNull(LiveRecoveryPolicy.restore(job.copy(liveReadyThroughUs = 21_000_000L), "ar", job.durationUs, listOf(segment), listOf(row)))
        assertNull(LiveRecoveryPolicy.restore(job, "ar", job.durationUs, emptyList(), emptyList()))
    }
}
