package com.transvibe.app

import com.transvibe.app.diagnostics.PerformanceStage
import com.transvibe.app.diagnostics.ProcessingPerformance
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ComprehensiveStageReportTest {
    @Test fun distinguishesReturnedThrownCancelledAndObserved() = runBlocking {
        var now = 0L
        val report = ProcessingPerformance({ now }, { null }, { null })
        report.measure(PerformanceStage.ASR) { now += 10L }
        try {
            report.measure(PerformanceStage.ASR) { now += 20L; error("fixture") }
            fail("expected failure")
        } catch (_: IllegalStateException) {}
        try {
            report.measure(PerformanceStage.ASR) { now += 30L; throw CancellationException("fixture") }
            fail("expected cancellation")
        } catch (_: CancellationException) {}
        report.recordElapsed(PerformanceStage.ASR, 5L)
        assertEquals("stage=ASR calls=4 totalMs=65 minMs=5 maxMs=30 returned=1 thrown=1 cancelled=1 observed=1",
            report.stageDetails().single { it.startsWith("stage=ASR ") })
    }

    @Test fun everyStageIsPresentAndUnenteredIsNotZeroDuration() {
        val report = ProcessingPerformance({ 0L }, { null }, { null })
        assertEquals(PerformanceStage.entries.size, report.stageDetails().size)
        assertTrue(report.stageDetails().all {
            it.contains("calls=0 totalMs=NA minMs=NA maxMs=NA")
        })
    }

    @Test fun resultFailureReturnIsNotMislabelledAsSuccess() = runBlocking {
        val report = ProcessingPerformance({ 0L }, { null }, { null })
        val result = report.measure(PerformanceStage.INSPECT) {
            Result.failure<Unit>(IllegalStateException("fixture"))
        }
        assertTrue(result.isFailure)
        assertEquals("stage=INSPECT calls=1 totalMs=0 minMs=0 maxMs=0 returned=1 thrown=0 cancelled=0 observed=0",
            report.stageDetails().single { it.startsWith("stage=INSPECT ") })
    }
}
