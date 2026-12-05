"""Player page/context and resume lead must remain inside persisted coverage."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[2] / "app/src/main/java/com/transvibe/app"

class IntervalPlaybackContracts(unittest.TestCase):
    def test_range_and_page_checks_are_interval_aware(self):
        state = (ROOT / "processing/ProgressivePlayback.kt").read_text()
        page = (ROOT / "processing/LiveSubtitleRange.kt").read_text()
        seek = (ROOT / "processing/ProgressiveSeekPolicy.kt").read_text()
        player = (ROOT / "presentation/screens/PlayerPreviewScreen.kt").read_text()
        self.assertIn("coverage.contiguousThroughUs", state)
        self.assertIn("verifiedIntervals.firstOrNull { it.contains(positionUs) }", state)
        self.assertIn("coverage.readySpanAt(positionMs)", page)
        self.assertIn("maxOf(span.startUs, start - CONTEXT_US)", page)
        self.assertIn("published.coversRange(range.readStartUs, range.readEndUs)", seek)
        self.assertIn("coverage?.readySpanAt(positionMs)?.endUs", seek)
        self.assertIn("LivePageRetentionPolicy.select(pagePosition, matchingLive,", player)
        retention = (ROOT / "processing/LivePageRetentionPolicy.kt").read_text()
        self.assertIn("LiveSubtitleRange.forCoverage(positionMs, published)", retention)
        self.assertIn("ProgressiveSeekPolicy.canUsePage(published, loaded, page, positionMs)", retention)
        self.assertIn("verifiedIntervals = emptyList()", player)

    def test_production_handoff_publishes_only_committed_coverage(self):
        orchestrator = (ROOT / "processing/ProcessingOrchestrator.kt").read_text()
        self.assertIn("loop.run(handoff.job", orchestrator)
        self.assertIn("previous.withVerifiedCoverage(coverage, false)", orchestrator)
        self.assertLess(orchestrator.index("producer.join()"), orchestrator.index("VerifiedRangeWorkLoop.withExecutor("))
        self.assertIn("decoder.streamDecodedPcm(mediaUri, trackIndex, resumeFromUs)", orchestrator)

if __name__ == "__main__":
    unittest.main()
