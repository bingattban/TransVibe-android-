"""Keep video export capability honest and saved-player lookup isolated."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[2] / "app/src/main/java/com/transvibe/app"

class Mp4PreflightContract(unittest.TestCase):
    def test_both_saved_screens_share_job_scoped_preflight(self):
        for name in ("PlayerPreviewScreen.kt", "ResultsEditorScreen.kt"):
            s = (ROOT / "presentation/screens" / name).read_text()
            self.assertIn("viewModel.requestVideoBurnInCheck(jobId)", s)
        vm = (ROOT / "presentation/TransVibeViewModel.kt").read_text()
        self.assertIn("VideoBurnInPreflight.rejection(", vm)
        self.assertIn("NOT_SUPPORTED_YET: MP4 renderer has not been integrated and verified.", vm)

    def test_live_lookup_keeps_coverage_gate(self):
        s = (ROOT / "presentation/screens/PlayerPreviewScreen.kt").read_text()
        self.assertIn("if (liveMode) null else SavedCueIndex(currentCues)", s)
        self.assertIn("ProgressiveSeekPolicy.canUsePage(matchingLive, loadedCoverage, loadedRange, currentPosMs)", s)
        self.assertIn("findLiveCue(currentCues, currentPosMs * 1000L)", s)
        self.assertIn("else savedCueIndex?.find(currentPosMs * 1000L)", s)

if __name__ == "__main__":
    unittest.main()
