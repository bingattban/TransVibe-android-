"""Staged owner processing and benchmark presentation contracts."""
from pathlib import Path
import unittest

UI = Path(__file__).resolve().parents[2] / "app/src/main/java/com/transvibe/app/presentation/screens"

class OwnerProcessingBenchmark(unittest.TestCase):
    def test_processing_keeps_distinct_translation_progress_and_failure_diagnostics(self):
        s = (UI / "ProcessingScreen.kt").read_text(encoding="utf-8")
        self.assertEqual(s.count('fontFeatureSettings = "tnum"'), 2)
        self.assertIn("CircularProgressIndicator(", s)
        self.assertNotIn("height(9.dp)", s)
        for token in ("TranslationPackPreflight.FAILED_STAGE", "TRANSLATION_PACK_MISSING",
                      "AUDIO_NO_PCM", "VAD_NO_SPEECH", "ASR_NO_TRANSCRIPT",
                      "Translation continues independently after audio reaches 100%",
                      "it.jobId == jobId && it.running && it.canPlay(0L)",
                      "onWatchVideo(ready.jobId)", "onOpenResults(jobId!!)",
                      "viewModel.cancelProcessing(app)", "onClick = onBackHome"):
            self.assertIn(token, s)

    def test_freeze_notification_requires_observed_approval(self):
        s = (UI / "BenchmarkScreen.kt").read_text(encoding="utf-8")
        for token in ("leading = {", "LocalAppSnackbar.current",
                      "LaunchedEffect(tinyFreeze?.approvedByOwner, awaitingFreezeConfirmation, isArabic)",
                      "if (awaitingFreezeConfirmation && tinyFreeze?.approvedByOwner == true)",
                      "awaitingFreezeConfirmation = false", "awaitingFreezeConfirmation = true",
                      "viewModel.approveModelFreeze(ModelCatalog.WHISPER_TINY_ID)",
                      "viewModel.runTinyBenchmarkStudy(corpusUri)",
                      "first 30 seconds of English speech", "Sampled PSS max:"):
            self.assertIn(token, s)
        self.assertEqual(s.count("showSnackbar("), 1)
        self.assertLess(s.index("if (awaitingFreezeConfirmation && tinyFreeze?.approvedByOwner == true)"),
                        s.index("showSnackbar("))
        self.assertLess(s.index("showSnackbar("), s.index("viewModel.approveModelFreeze("))

if __name__ == "__main__":
    unittest.main()
