package com.transvibe.app

import com.transvibe.app.diagnostics.ProcessingPerformance
import com.transvibe.app.diagnostics.PerformanceOutcome
import com.transvibe.app.diagnostics.PerformanceStage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class AsrInputMetricsTest {
    private fun fields(metric: ProcessingPerformance, outcome: PerformanceOutcome) =
        metric.summary(outcome).split(" ").associate { it.substringBefore("=") to it.substringAfter("=") }

    @Test fun noInputMeasurementsRemainUnavailable() {
        val result = fields(ProcessingPerformance({ 0L }, { null }, { null }), PerformanceOutcome.FAILED)
        assertEquals("0", result["asrInputMeasuredCalls"])
        assertEquals("NA", result["asrInputAudioUs"])
        assertEquals("NA", result["asrInputShortCalls"])
        assertEquals("NA", result["asrInputMaxUs"])
    }

    @Test fun actualPcmDurationAndShortCallCountAreMeasured() = runTest {
        val metric = ProcessingPerformance({ 0L }, { null }, { null })
        for ((samples, rate) in listOf(8000 to 16000, 16000 to 16000, 48000 to 16000)) {
            metric.measure(PerformanceStage.ASR) { metric.recordAsrInput(samples, rate) }
        }
        val result = fields(metric, PerformanceOutcome.COMPLETED)
        assertEquals("3", result["asrInputMeasuredCalls"])
        assertEquals("4500000", result["asrInputAudioUs"])
        assertEquals("1", result["asrInputShortCalls"])
        assertEquals("3000000", result["asrInputMaxUs"])
    }

    @Test fun invalidInputsDoNotInventMeasurements() {
        val metric = ProcessingPerformance({ 0L }, { null }, { null })
        metric.recordAsrInput(0, 16000)
        metric.recordAsrInput(100, 0)
        metric.recordAsrInput(-1, 16000)
        assertEquals("0", fields(metric, PerformanceOutcome.FAILED)["asrInputMeasuredCalls"])
    }

    @Test fun cancelledAsrStillCountsSubmittedPcm() = runTest {
        val metric = ProcessingPerformance({ 0L }, { null }, { null })
        try {
            metric.measure(PerformanceStage.ASR) {
                metric.recordAsrInput(4000, 16000)
                throw CancellationException("cancel")
            }
            fail("Cancellation must propagate")
        } catch (_: CancellationException) {
            val result = fields(metric, PerformanceOutcome.CANCELLED)
            assertEquals("1", result["asrAttempts"])
            assertEquals("1", result["asrInputMeasuredCalls"])
            assertEquals("250000", result["asrInputAudioUs"])
        }
    }
}
