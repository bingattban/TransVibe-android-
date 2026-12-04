"""Live controls must respect persisted coverage and manual playback intent."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[2] / "app/src/main/java/com/transvibe/app"

class ProgressiveSeekContracts(unittest.TestCase):
    def test_live_seeks_use_one_coverage_gate(self):
        src = (ROOT / "presentation/screens/PlayerPreviewScreen.kt").read_text()
        self.assertIn("useController = !liveMode", src)
        self.assertIn("fun requestLiveSeek(positionMs: Long)", src)
        self.assertIn("ProgressiveSeekPolicy.canUsePage(matchingLive, loadedCoverage, loadedRange, requested)", src)
        self.assertIn("pendingSeekMs = requested", src)
        self.assertIn("if (liveMode) requestLiveSeek(it.startUs / 1000L)", src)
        self.assertIn("onValueChangeFinished", src)

    def test_resume_hysteresis_and_manual_pause_are_separate(self):
        src = (ROOT / "presentation/screens/PlayerPreviewScreen.kt").read_text()
        self.assertIn("if (!wantsPlayback)", src)
        self.assertIn("ProgressiveSeekPolicy.canResume(loadedCoverage, player.currentPosition, durationMs)", src)
        stop = src[src.index("if (event == Lifecycle.Event.ON_STOP)"):]
        self.assertLess(stop.index("wantsPlayback = false"), stop.index("player.pause()"))
        self.assertIn("pendingSeekMs = null", stop)
        self.assertIn("إلغاء الانتقال", src)

if __name__ == "__main__":
    unittest.main()
