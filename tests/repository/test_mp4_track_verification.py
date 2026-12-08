from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[2] / "app/src/main/java/com/transvibe/app/subtitles"

class Mp4TrackVerificationContract(unittest.TestCase):
    def test_source_before_render_and_output_before_handoff(self):
        source = (ROOT / "Media3BurnInRenderer.kt").read_text()
        self.assertLess(source.index("Mp4TrackVerification.requireVideoSource("), source.index("File.createTempFile("))
        self.assertLess(source.index("Mp4TrackVerification.requireOutput("), source.index("keep = true"))
        self.assertIn("if (!keep) temp.delete()", source)

    def test_pss_is_observation_and_not_peak(self):
        source = (ROOT / "Media3BurnInRenderer.kt").read_text()
        self.assertIn("android.os.Debug.getPss()", source)
        self.assertIn("pssBeforeKiB = pssBefore", source)
        self.assertIn("pssAfterKiB = pssAfter", source)

if __name__ == "__main__":
    unittest.main()
