package com.transvibe.app

import com.transvibe.app.diagnostics.ProcessingPerformance
import com.transvibe.app.diagnostics.PerformanceStage
import com.transvibe.app.diagnostics.PerformanceOutcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class ProcessingPerformanceTest {
    @Test fun fullJobRtfUsesWallTimeNotSumOfOverlappingStages() = runTest {
        var now = 0L
        val metric = ProcessingPerformance({ now }, { 100L }, { 1 })
        metric.setInput(20_000L, false)
        metric.measure(PerformanceStage.STREAM) {
            now += 1_000
            metric.measure(PerformanceStage.ASR) { now += 4_000 }
            now += 1_000
        }
        metric.measure(PerformanceStage.TRANSLATE) { now += 4_000 }
        val summary = metric.summary(PerformanceOutcome.COMPLETED)
        assertTrue(summary.contains("wallMs=10000"))
        assertTrue(summary.contains("streamWallMs=6000"))
        assertTrue(summary.contains("asrCallWallMs=4000"))
        assertTrue(summary.contains("fullJobRtf=0.5000"))
    }

    @Test fun failedCancelledRetriedAndZeroDurationNeverPublishFullRtf() {
        var now = 0L
        val metric = ProcessingPerformance({ now }, { null }, { null })
        now = 100L
        assertTrue(metric.summary(PerformanceOutcome.COMPLETED).contains("fullJobRtf=NA"))
        metric.setInput(200L, false)
        assertTrue(metric.summary(PerformanceOutcome.FAILED).contains("fullJobRtf=NA"))
        assertTrue(metric.summary(PerformanceOutcome.CANCELLED).contains("fullJobRtf=NA"))
        metric.setInput(200L, true)
        assertTrue(metric.summary(PerformanceOutcome.COMPLETED).contains("fullJobRtf=NA"))
    }

    @Test fun samplingRateLimitedAndOnlyValidValuesCountTowardMaximum() {
        var now = 0L
        var reads = 0
        var pss = 100L
        var temp = 1
        val metric = ProcessingPerformance({ now }, { reads++; pss }, { temp })
        metric.sample()
        now = 4999L
        metric.sample()
        assertEquals(1, reads)
        now = 5000L
        pss = 200L
        temp = 4
        metric.sample()
        pss = 0L
        temp = -1
        metric.sample(force = true)
        val summary = metric.summary(PerformanceOutcome.COMPLETED)
        assertEquals(3, reads)
        assertTrue(summary.contains("sampledPssMaxKb=200"))
        assertTrue(summary.contains("sampledThermalMax=4"))
        assertTrue(summary.contains("samples=3"))
    }

    @Test fun samplerFailuresDoNotFailProcessingAndMissingValuesStayUnknown() {
        val metric = ProcessingPerformance({ 0L }, { error("unavailable") }, { null })
        metric.sample()
        val summary = metric.summary(PerformanceOutcome.FAILED)
        assertTrue(summary.contains("sampledPssMaxKb=NA"))
        assertTrue(summary.contains("sampledThermalMax=NA"))
        assertTrue(summary.contains("translationWallMs=NA"))
    }

    @Test fun cancelledAttemptStillRecordsDurationAndPropagatesCancellation() = runTest {
        var now = 0L
        val metric = ProcessingPerformance({ now }, { null }, { null })
        try {
            metric.measure(PerformanceStage.ASR) {
                now = 123L
                throw CancellationException("test")
            }
            fail("Cancellation must propagate")
        } catch (_: CancellationException) {
            val summary = metric.summary(PerformanceOutcome.CANCELLED)
            assertTrue(summary.contains("asrAttempts=1"))
            assertTrue(summary.contains("asrCallWallMs=123"))
            assertTrue(summary.contains("fullJobRtf=NA"))
        }
    }

    @Test fun independentRangesHaveSeparateTimingAndCommittedCounts() = runTest {
        var now = 0L
        val metric = ProcessingPerformance({ now }, { null }, { null })
        assertTrue(metric.summary(PerformanceOutcome.FAILED).contains("verifiedRangeWallMs=NA"))
        metric.measure(PerformanceStage.VERIFIED_RANGES) {
            now += 500L
            metric.recordCommittedRange(true, 20_000_000L)
            now += 300L
            metric.recordCommittedRange(false, 10_000_000L)
        }
        val summary = metric.summary(PerformanceOutcome.COMPLETED)
        assertTrue(summary.contains("verifiedRangeWallMs=800"))
        assertTrue(summary.contains("priorityRanges=1 gapRanges=1 committedRangeUs=30000000"))
    }

    @Test fun failedRangeTimeIsRecordedWithoutCountingUncommittedWork() = runTest {
        var now = 0L
        val metric = ProcessingPerformance({ now }, { null }, { null })
        try {
            metric.measure(PerformanceStage.VERIFIED_RANGES) {
                now += 200L
                throw CancellationException("test")
            }
            fail("Cancellation must propagate")
        } catch (_: CancellationException) {
            val summary = metric.summary(PerformanceOutcome.CANCELLED)
            assertTrue(summary.contains("verifiedRangeWallMs=200"))
            assertTrue(summary.contains("priorityRanges=0 gapRanges=0 committedRangeUs=0"))
        }
    }

    @Test fun pcmHighWaterAndRemainingAreReportedSeparately() {
        val metric = ProcessingPerformance({ 0L }, { null }, { null })
        metric.recordPcm(1000, 0)
        val summary = metric.summary(PerformanceOutcome.FAILED)
        assertTrue(summary.contains("pcmPeakBytes=1000"))
        assertTrue(summary.contains("pcmRemainingBytes=0"))
    }
}
