"""Acceptance guards; real playback and model accuracy remain on-device tests."""
from pathlib import Path
import re
import unittest

ROOT = Path(__file__).resolve().parents[2]

class ProgressiveAcceptance(unittest.TestCase):
    def test_controller_and_overlay_require_matching_published_and_loaded_page(self):
        source = (ROOT / "app/src/main/java/com/transvibe/app/presentation/screens/PlayerPreviewScreen.kt").read_text()
        policy = (ROOT / "app/src/main/java/com/transvibe/app/processing/ProgressiveSeekPolicy.kt").read_text()
        self.assertIn("published.jobId == loaded.jobId", policy)
        self.assertIn("published.canPlay(positionMs) && loaded.canPlay(positionMs)", policy)
        self.assertIn("range?.contains(positionMs) == true", policy)
        self.assertGreaterEqual(source.count("ProgressiveSeekPolicy.canUsePage("), 4)
        self.assertIn("currentCoroutineContext().ensureActive()", source)
        self.assertIn("LIVE_JOB_UNAVAILABLE", source)
        self.assertIn("ProgressiveSeekPolicy.cannotReach(matchingLive, requested)", source)
        self.assertIn("player.playbackState == androidx.media3.common.Player.STATE_ENDED", source)

    def test_device_acceptance_remains_pending_and_covers_all_models(self):
        manifest = (ROOT / "MODEL_MANIFEST.md").read_text()
        protocol = (ROOT / "docs/PROGRESSIVE_DEVICE_ACCEPTANCE_AR.md").read_text()
        ids = re.findall(r"^\| `([^`]+)` \|", manifest, re.M)
        self.assertEqual(len(ids), 8)
        for model in ids:
            self.assertIn(model, protocol)
        for marker in ("DEVICE_ACCEPTANCE=PENDING", "OWNER_APPROVAL=PENDING", "firstPlayableMs", "fullJobRtf", "SRT", "VTT"):
            self.assertIn(marker, protocol)

if __name__ == "__main__":
    unittest.main()
