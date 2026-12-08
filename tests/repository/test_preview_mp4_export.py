from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[2] / "app/src/main/java/com/transvibe/app"

class PreviewMp4ExportContract(unittest.TestCase):
    def test_both_saved_screens_use_preview_only_panel(self):
        for name in ("ResultsEditorScreen.kt", "PlayerPreviewScreen.kt"):
            source = (ROOT / "presentation/screens" / name).read_text()
            self.assertIn("PreviewMp4ExportPanel(jobId, viewModel, isArabic,", source)
        panel = (ROOT / "presentation/screens/PreviewMp4ExportPanel.kt").read_text()
        self.assertIn('if (BuildConfig.VARIANT_LABEL != "preview") return', panel)
        self.assertIn("loadCuesForJob(jobId)", panel)
        self.assertIn("VideoBurnInPreflight.rejection(jobId, job.jobId,", panel)
        self.assertIn('CreateDocument("video/mp4")', panel)

    def test_publication_refuses_overwrite_and_checks_written_size(self):
        source = (ROOT / "subtitles/Mp4SafPublisher.kt").read_text()
        self.assertIn('openFileDescriptor(destination, "rw")', source)
        self.assertNotIn('openFileDescriptor(destination, "rwt")', source)
        self.assertIn("Mp4PublicationPolicy.requireNewDestination(", source)
        self.assertIn("Mp4PublicationPolicy.requireComplete(expected, copied, fd.statSize)", source)

if __name__ == "__main__":
    unittest.main()
