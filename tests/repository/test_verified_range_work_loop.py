"""Range work loop requires durable receipts before updating interval coverage."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[2] / "app/src/main/java/com/transvibe/app"

class VerifiedRangeWorkLoopContracts(unittest.TestCase):
    def test_real_range_pipeline_and_fairness(self):
        s = (ROOT / "processing/VerifiedRangeWorkLoop.kt").read_text()
        for marker in ("PriorityRangeScheduler.next(", "VerifiedRangePcmReader.read(",
                       "executor.execute(job, profile, pcm, index)",
                       "dao.getVerifiedRanges(job.jobId)", "dao.maxSavedSourceIndex(job.jobId)",
                       "allowPriority = work.kind != RangeWorkKind.PRIORITY",
                       "RANGE_HANDOFF_UNVERIFIED_TAIL", "RANGE_HANDOFF_RECOVERY_REQUIRED"):
            self.assertIn(marker, s)
        self.assertLess(s.index("RANGE_RECEIPT_MISMATCH"), s.index("coverage = coverage.add(work.range)"))
        self.assertLess(s.index("coverage = coverage.add(work.range)"), s.index("onCommitted(work, coverage)"))
        self.assertIn("coverage.isComplete(job.durationUs)", s)
        self.assertLess(s.index("RANGE_EXECUTOR_JOB_MISMATCH"), s.index("val saved = receipts()"))
        self.assertIn("boundJob = job", s)

    def test_no_implicit_production_switch_or_checkpoint_mutation(self):
        s = (ROOT / "processing/VerifiedRangeWorkLoop.kt").read_text()
        for token in ("saveLiveCoverage(", "advanceAsrCheckpoint(", "JobState.COMPLETED", "_progressivePlayback"):
            self.assertNotIn(token, s)
        orchestrator = (ROOT / "processing/ProcessingOrchestrator.kt").read_text()
        self.assertIn("VerifiedRangeWorkLoop.withExecutor(", orchestrator)
        self.assertLess(orchestrator.index("producer.join()"), orchestrator.index("VerifiedRangeWorkLoop.withExecutor("))

if __name__ == "__main__":
    unittest.main()
