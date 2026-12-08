from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[2] / "app/src/main/java/com/transvibe/app/subtitles"

class Mp4BidiLayoutContract(unittest.TestCase):
    def test_renderer_uses_android_shaping_and_wraps_inside_video(self):
        renderer = (ROOT / "Media3BurnInRenderer.kt").read_text()
        overlay = (ROOT / "BidiSubtitleBitmapOverlay.kt").read_text()
        self.assertIn("BidiSubtitleBitmapOverlay(timeline)", renderer)
        self.assertIn("TextDirectionHeuristics.FIRSTSTRONG_LTR", overlay)
        self.assertIn("StaticLayout.Builder.obtain(text, 0, text.length", overlay)
        self.assertIn("BurnInLayoutBounds.forFrame(videoSize.width, videoSize.height)", overlay)
        self.assertIn("MP4_SUBTITLE_DOES_NOT_FIT", overlay)
        self.assertNotIn(".reversed()", overlay)
        self.assertNotIn(".setEllipsize(", overlay)

    def test_gap_is_hidden_and_current_cue_is_cached(self):
        overlay = (ROOT / "BidiSubtitleBitmapOverlay.kt").read_text()
        self.assertIn("timeline.textAt(presentationTimeUs) ?: return transparent", overlay)
        self.assertIn("if (text == lastText)", overlay)
        self.assertIn("setAlphaScale(0f)", overlay)

if __name__ == "__main__":
    unittest.main()
