"""A shadow schedule cannot authorize playback or modify the ASR checkpoint."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[2] / "app/src/main/java/com/transvibe/app"

class PriorityRangeSchedulerContracts(unittest.TestCase):
    def test_range_planning_is_separate_from_decode_and_coverage_publication(self):
        src = (ROOT / "processing/ProcessingOrchestrator.kt").read_text()
        self.assertIn("PriorityRangeScheduler.previewPriority(", src)
        self.assertIn("rangePlanOnly=true", src)
        self.assertIn("decoder.streamDecodedPcm(mediaUri, trackIndex, resumeFromUs)", src)
        # The sequential producer may attach timing to the shared decoder only
        # with an unbounded end; scheduling must not launch a separate decode.
        self.assertEqual(src.count("decoder.streamDecodedRange("), 1)
        self.assertIn("decoder.streamDecodedRange(mediaUri, trackIndex, resumeFromUs, null) { ms ->", src)
        producer = src[src.index("val producer = launch"):src.index("val consumer = launch")]
        self.assertLess(producer.index("decoder.streamDecodedRange("), producer.index("PriorityRangeScheduler.previewPriority("))
        self.assertIn("telemetry.recordElapsed(PerformanceStage.DECODE, ms)", producer)
        self.assertNotIn("saveLiveCoverage(jobId, candidate", src)
        self.assertNotIn("commitAsrSegment(candidate", src)

    def test_scheduler_only_uses_proven_coverage_and_bounded_gaps(self):
        policy = (ROOT / "processing/PriorityRangeScheduler.kt").read_text()
        self.assertIn("coverage.missingWithin(durationUs)", policy)
        self.assertIn("next.startUs <= last.endUs", policy)
        self.assertIn("minOf(MAX_RANGE_US, gapEndUs - startUs)", policy)
        self.assertIn("published.jobId != demand.jobId", policy)
        self.assertIn("allowPriority=false", policy)
        self.assertNotIn("jobDao", policy)

if __name__ == "__main__":
    unittest.main()
