package com.transvibe.app

import com.transvibe.app.persistence.JobEntity
import com.transvibe.app.persistence.VerifiedSubtitleRangeEntity
import com.transvibe.app.processing.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class VerifiedRangeWorkLoopTest {
    private val job = JobEntity("j", "uri", "title", "media", 100_000_000L,
        0, "model", "engine", "model", "sha", "ar", "ar", 1, 1,
        "RECOGNIZING", 10_000_000L, null, null, 0L, 0L, 10_000_000L)

    @Test fun priorityThenEarliestGapAndCompleteCoverage() = runBlocking {
        val rows = mutableListOf<VerifiedSubtitleRangeEntity>()
        val work = mutableListOf<RangeWork>()
        val loop = VerifiedRangeWorkLoop({ rows.toList() }) { range ->
            rows.add(VerifiedSubtitleRangeEntity(job.jobId, range.startUs, range.endUs, "ar", 1))
            1
        }
        val coverage = loop.run(job, { PlaybackDemand("j", 70_000L) }) { w, c ->
            work.add(w)
            if (work.size == 1) assertEquals(10_000_000L, c.contiguousThroughUs)
        }
        assertEquals(RangeWorkKind.PRIORITY, work.first().kind)
        assertEquals(68_000_000L, work.first().range.startUs)
        assertEquals(RangeWorkKind.FILL_GAP, work[1].kind)
        assertEquals(10_000_000L, work[1].range.startUs)
        assertTrue(coverage.isComplete(job.durationUs))
        assertEquals(job.durationUs - 10_000_000L, rows.sumOf { it.endUs - it.startUs })
        assertEquals(rows.size, rows.toSet().size)
    }

    @Test fun foreignDemandDoesNotJumpAndChangingDemandCannotStarveGaps() = runBlocking {
        val rows = mutableListOf<VerifiedSubtitleRangeEntity>()
        val work = mutableListOf<RangeWork>()
        val loop = VerifiedRangeWorkLoop({ rows.toList() }) { r ->
            rows.add(VerifiedSubtitleRangeEntity("j", r.startUs, r.endUs, "ar", 0))
            0
        }
        loop.run(job, { if (work.isEmpty()) PlaybackDemand("other", 90_000L)
                         else PlaybackDemand("j", 90_000L) }) { w, _ -> work.add(w) }
        assertEquals(RangeWorkKind.FILL_GAP, work.first().kind)
        assertTrue(work.zipWithNext().none { (a,b) ->
            a.kind == RangeWorkKind.PRIORITY && b.kind == RangeWorkKind.PRIORITY })
    }

    @Test fun missingOrWrongReceiptCannotPublishCoverage() = runBlocking {
        val rows = mutableListOf<VerifiedSubtitleRangeEntity>()
        val loop = VerifiedRangeWorkLoop({ rows.toList() }) { r ->
            rows.add(VerifiedSubtitleRangeEntity("j", r.startUs, r.endUs, "en", 1))
            1
        }
        try {
            loop.run(job, { null }) { _, _ -> fail("invalid receipt published") }
            fail("invalid receipt accepted")
        } catch (e: IllegalStateException) {
            assertEquals("RANGE_RECEIPT_MISMATCH", e.message)
        }
    }

    @Test fun failedRangeStopsWithoutPublishingOrSkippingIt() = runBlocking {
        val rows = mutableListOf<VerifiedSubtitleRangeEntity>()
        var calls = 0
        var published = 0
        val loop = VerifiedRangeWorkLoop({ rows.toList() }) { r ->
            calls++
            if (calls == 2) error("range failed")
            rows.add(VerifiedSubtitleRangeEntity("j", r.startUs, r.endUs, "ar", 1))
            1
        }
        try {
            loop.run(job, { null }) { _, _ -> published++ }
            fail("failed range accepted")
        } catch (e: IllegalStateException) { assertEquals("range failed", e.message) }
        assertEquals(2, calls)
        assertEquals(1, published)
        assertEquals(1, rows.size)
    }

    @Test fun cancellationPropagatesWithoutPublishing() = runBlocking {
        val loop = VerifiedRangeWorkLoop({ emptyList() }) { throw CancellationException("cancel") }
        try {
            loop.run(job, { null }) { _, _ -> fail("cancelled range published") }
            fail("cancellation swallowed")
        } catch (_: CancellationException) {}
    }

    @Test fun staleReceiptsAndUnverifiedTailBlockHandoff() = runBlocking {
        val row = VerifiedSubtitleRangeEntity("j", 40_000_000L, 60_000_000L, "ar", 1)
        val loop = VerifiedRangeWorkLoop({ listOf(row) }) { error("unexpected execution") }
        try {
            loop.run(job, { null }) { _, _ -> fail("unexpected publication") }
            fail("stale receipts accepted")
        } catch (e: IllegalStateException) { assertEquals("RANGE_HANDOFF_RECOVERY_REQUIRED", e.message) }
        try {
            loop.run(job.copy(lastCheckpointUs = 12_000_000L), { null }) { _, _ -> fail("unexpected publication") }
            fail("unverified tail accepted")
        } catch (e: IllegalArgumentException) { assertEquals("RANGE_HANDOFF_UNVERIFIED_TAIL", e.message) }
    }
}
