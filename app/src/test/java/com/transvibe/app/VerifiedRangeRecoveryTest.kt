package com.transvibe.app

import com.transvibe.app.persistence.*
import com.transvibe.app.processing.*
import com.transvibe.app.translation.TranslationReusePolicy
import com.transvibe.app.translation.TranslationRoutingPolicy
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class VerifiedRangeRecoveryTest {
    private val job = JobEntity("j", "uri", "title", "media", 100_000_000L,
        0, "model", "engine", "model", "sha", "ar", "ar", 1, 1,
        "RECOGNIZING", 10_000_000L, null, null, 0L, 0L, 10_000_000L)
    private fun segment(id: String, start: Long, end: Long) =
        TranscriptSegmentEntity(id, "j", 1, 0, start, end, "مرحبا", "ar", "engine", "model")
    private fun translation(s: TranscriptSegmentEntity) =
        TranslationEntity(s.segmentId, "j", "ar", "ar", null, s.originalText, "NOT_REQUIRED",
            "NOT_REQUIRED", 0L, TranslationReusePolicy.fingerprint(job, s, TranslationRoutingPolicy.planRoute("ar", "ar")))
    private val prefix = segment("prefix", 0L, 2_000_000L)
    private val distant = segment("distant", 42_000_000L, 44_000_000L)
    private val receipt = VerifiedSubtitleRangeEntity("j", 40_000_000L, 60_000_000L, "ar", 1)
    private val snapshot = RangeRecoverySnapshot(job, listOf(receipt), listOf(prefix, distant),
        listOf(translation(prefix), translation(distant)))

    private fun reject(block: () -> Unit) {
        try { block(); fail("Invalid recovery accepted") } catch (_: IllegalArgumentException) {}
    }

    @Test fun distantReceiptDoesNotBridgeGap() {
        val coverage = VerifiedRangeRecovery.restore(job, snapshot)
        assertEquals(10_000_000L, coverage.contiguousThroughUs)
        assertEquals(listOf(MediaTimeRange(10_000_000L, 40_000_000L),
            MediaTimeRange(60_000_000L, 100_000_000L)), coverage.missingWithin(job.durationUs))
    }

    @Test fun missingTranslationAndUnprovenRowsAreRejected() {
        reject { VerifiedRangeRecovery.restore(job, snapshot.copy(translations = listOf(translation(prefix)))) }
        val orphan = segment("orphan", 20_000_000L, 21_000_000L)
        reject { VerifiedRangeRecovery.restore(job, snapshot.copy(
            segments = snapshot.segments + orphan, translations = snapshot.translations + translation(orphan))) }
    }

    @Test fun crossingOverlapAndReceiptCountsAreRejected() {
        reject { VerifiedRangeRecovery.restore(job, snapshot.copy(receipts = listOf(receipt.copy(cueCount = 2)))) }
        reject { VerifiedRangeRecovery.restore(job, snapshot.copy(receipts = listOf(receipt,
            receipt.copy(startUs = 50_000_000L, endUs = 65_000_000L, cueCount = 0)))) }
        reject { VerifiedRangeRecovery.restore(job, snapshot.copy(receipts = listOf(receipt.copy(startUs = 43_000_000L)))) }
    }

    @Test fun changedJobOrStaleFingerprintRejected() {
        reject { VerifiedRangeRecovery.restore(job.copy(modelSha256 = "other"), snapshot) }
        reject { VerifiedRangeRecovery.restore(job, snapshot.copy(translations = listOf(
            translation(prefix), translation(distant).copy(inputFingerprint = "stale")))) }
    }

    @Test fun boundExecutorRejectsForeignJobBeforeReadingOrDecoding() = runBlocking {
        val loop = VerifiedRangeWorkLoop({ error("unexpected receipt read") }, boundJob = job) {
            error("unexpected decode")
        }
        try {
            loop.run(job.copy(jobId = "foreign"), { null }) { _, _ -> fail("unexpected publication") }
            fail("foreign job accepted")
        } catch (e: IllegalArgumentException) {
            assertEquals("RANGE_EXECUTOR_JOB_MISMATCH", e.message)
        }
    }

    @Test fun cancellationAfterDurableCommitRecoversWithoutRepeatingRange() = runBlocking {
        val rows = mutableListOf<VerifiedSubtitleRangeEntity>()
        val initial = snapshot.copy(receipts = emptyList(), segments = listOf(prefix),
            translations = listOf(translation(prefix)))
        val first = VerifiedRangeWorkLoop({ rows.toList() }, boundJob = job) { r ->
            rows.add(VerifiedSubtitleRangeEntity("j", r.startUs, r.endUs, "ar", 0))
            0
        }
        try {
            first.run(job, { PlaybackDemand("j", 70_000L) }, initial) { _, _ ->
                throw kotlinx.coroutines.CancellationException("after commit")
            }
            fail("cancellation swallowed")
        } catch (_: kotlinx.coroutines.CancellationException) {}
        val committed = rows.single()
        val recovered = initial.copy(receipts = rows.toList())
        val works = mutableListOf<RangeWork>()
        val second = VerifiedRangeWorkLoop({ rows.toList() }, boundJob = job) { r ->
            rows.add(VerifiedSubtitleRangeEntity("j", r.startUs, r.endUs, "ar", 0))
            0
        }
        val result = second.run(job, { PlaybackDemand("j", 90_000L) }, recovered) { w, _ ->
            works.add(w)
        }
        assertTrue(works.none { it.range.startUs < committed.endUs && it.range.endUs > committed.startUs })
        assertEquals(RangeWorkKind.FILL_GAP, works.first().kind)
        assertTrue(result.isComplete(job.durationUs))
    }

    @Test fun recoveredLoopSkipsAlreadySavedRangeAndFillsGapFirst() = runBlocking {
        val rows = mutableListOf(receipt)
        val work = mutableListOf<RangeWork>()
        val loop = VerifiedRangeWorkLoop({ rows.toList() }) { r ->
            rows.add(VerifiedSubtitleRangeEntity("j", r.startUs, r.endUs, "ar", 0))
            0
        }
        val result = loop.run(job, { PlaybackDemand("j", 90_000L) }, snapshot) { w, _ -> work.add(w) }
        assertEquals(RangeWorkKind.FILL_GAP, work.first().kind)
        assertEquals(10_000_000L, work.first().range.startUs)
        assertTrue(work.none { it.range.startUs < receipt.endUs && it.range.endUs > receipt.startUs })
        assertTrue(result.isComplete(job.durationUs))
    }
}
