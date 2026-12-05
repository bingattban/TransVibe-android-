from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[2] / "app/src/main/java/com/transvibe/app"

class SubtitleExportFilename(unittest.TestCase):
    def test_both_saf_launchers_use_current_job_media_title(self):
        s = (ROOT / "presentation/screens/ResultsEditorScreen.kt").read_text()
        self.assertIn("jobMeta?.takeIf { it.jobId == jobId }", s)
        self.assertIn("activeJobId == jobId && cues.isNotEmpty()", s)
        self.assertIn("srtLauncher.launch(SubtitleExportFileName.fromMediaTitle(it.mediaTitle, asVtt = false))", s)
        self.assertIn("vttLauncher.launch(SubtitleExportFileName.fromMediaTitle(it.mediaTitle, asVtt = true))", s)
        self.assertEqual(s.count("enabled = canExport"), 2)
        self.assertEqual(s.count("viewModel.activeJobEntity.value?.jobId == jobId"), 2)
        self.assertNotIn('launch("transvibe.srt")', s)
        self.assertNotIn('launch("transvibe.vtt")', s)

if __name__ == "__main__":
    unittest.main()
