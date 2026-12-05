"""Stage 10: redacted attempt timings must not change release/quality gates."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[2] / "app/src/main/java/com/transvibe/app"

class ProcessingPerformanceContract(unittest.TestCase):
    def test_real_pipeline_reports_monotonic_metrics_and_cleanup(self):
        src = (ROOT / "processing/ProcessingOrchestrator.kt").read_text()
        for marker in ("PerformanceStage.INSPECT", "PerformanceStage.MODEL_OPEN",
                       "PerformanceStage.STREAM", "PerformanceStage.ASR",
                       "PerformanceStage.TRANSLATE", "SystemClock.elapsedRealtime()",
                       "PerformanceOutcome.CANCELLED", "telemetry.recordPcm(",
                       "telemetry.summary(outcome)"):
            self.assertIn(marker, src)
        self.assertLess(src.index("jobDao.updateProgress(jobId, JobState.COMPLETED.name"),
                        src.index("outcome = PerformanceOutcome.COMPLETED"))
        self.assertLess(src.index("modelLifecycle.releaseLease(model.modelId)"),
                        src.index("telemetry.summary(outcome)"))

    def test_verified_range_measurement_only_counts_committed_callbacks(self):
        src = (ROOT / "processing/ProcessingOrchestrator.kt").read_text()
        metrics = (ROOT / "diagnostics/ProcessingPerformance.kt").read_text()
        self.assertIn("telemetry.measure(PerformanceStage.VERIFIED_RANGES)", src)
        callback = src.index("loop.run(handoff.job")
        self.assertGreater(src.index("telemetry.recordCommittedRange(", callback), callback)
        for key in ("verifiedRangeWallMs", "priorityRanges", "gapRanges", "committedRangeUs"):
            self.assertIn(key, metrics)

    def test_both_asr_paths_report_numeric_input_cost(self):
        src = (ROOT / "processing/ProcessingOrchestrator.kt").read_text()
        executor = (ROOT / "processing/VerifiedRangeExecutor.kt").read_text()
        metrics = (ROOT / "diagnostics/ProcessingPerformance.kt").read_text()
        self.assertIn("telemetry.measureAsrInput(seg.pcmSamples.size, independent = false)", src)
        self.assertIn("transcriptDao, telemetry)", src)
        self.assertIn("telemetry.measureAsrInput(audio.pcmSamples.size, independent = true", executor)
        self.assertIn("samples16k < 64_000", metrics)
        for key in ("asrInputCalls", "asrInputSamples", "asrShortCalls", "asrShortWallMs",
                    "rangeAsrCalls", "rangeAsrWallMs", "asrFailedInputCalls", "asrMaxInputWallMs"):
            self.assertIn(key, metrics)

    def test_metrics_use_bounded_sampling_and_full_job_only_rtf(self):
        src = (ROOT / "diagnostics/ProcessingPerformance.kt").read_text()
        self.assertIn("5_000L", src)
        self.assertIn("outcome == PerformanceOutcome.COMPLETED && !retry", src)
        self.assertIn("wall.toDouble() / audioMs", src)
        for forbidden in ("mediaUri", "mediaTitle", "originalText", "translatedText", "pcmSamples"):
            self.assertNotIn(forbidden, src)

if __name__ == "__main__":
    unittest.main()
