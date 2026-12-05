"""Avoid redundant page reads without relaxing the published interval gate."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[2] / "app/src/main/java/com/transvibe/app"

class LivePageRetention(unittest.TestCase):
    def test_bounded_page_reuse_requires_current_authority(self):
        policy = (ROOT / "processing/LivePageRetentionPolicy.kt").read_text()
        self.assertLess(policy.index("ProgressiveSeekPolicy.canUsePage("),
                        policy.index("return page"))
        self.assertIn("desired.endUs <= page.endUs", policy)
        self.assertIn("desired.readEndUs <= page.readEndUs", policy)
        self.assertIn("REFRESH_LEAD_MS = 5_000L", policy)
        player = (ROOT / "presentation/screens/PlayerPreviewScreen.kt").read_text()
        self.assertIn("LivePageRetentionPolicy.select(pagePosition, matchingLive,", player)
        self.assertIn("loadedCoverage, loadedRange) else null", player)
        self.assertIn("currentCoroutineContext().ensureActive()", player)
        self.assertIn("retryPage", player)

if __name__ == "__main__":
    unittest.main()
