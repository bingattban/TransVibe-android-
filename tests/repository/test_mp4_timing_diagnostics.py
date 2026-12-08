from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[2] / "app/src/main/java/com/transvibe/app"

class Mp4TimingDiagnosticsContract(unittest.TestCase):
    def test_track_duration_observed_after_sample_verification(self):
        inspector = (ROOT / "subtitles/Mp4TrackInspector.kt").read_text()
        self.assertIn("MediaFormat.KEY_DURATION", inspector)
        self.assertIn("maxVideoDurationUs", inspector)
        renderer = (ROOT / "subtitles/Media3BurnInRenderer.kt").read_text()
        self.assertLess(renderer.index("Mp4TrackVerification.requireOutput("),
                        renderer.index("val timing = Mp4TimingObservation("))
        self.assertIn("timing = timing", renderer)

    def test_diagnostics_remain_preview_only_and_distinguish_unknown(self):
        panel = (ROOT / "presentation/screens/PreviewMp4ExportPanel.kt").read_text()
        self.assertIn('if (BuildConfig.VARIANT_LABEL != "preview") return', panel)
        self.assertIn('else "Unavailable"', panel)
        self.assertIn("m.realTimeFactor", panel)
        self.assertIn("m.pssBeforeKiB", panel)
        self.assertIn("m.timing?.videoDeltaUs", panel)
        self.assertIn("m.timing?.audioDeltaUs", panel)
        self.assertIn("do not establish audio/subtitle synchronization", panel)

if __name__ == "__main__":
    unittest.main()
