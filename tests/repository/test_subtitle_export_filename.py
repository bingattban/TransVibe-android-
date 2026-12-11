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
        # Both subtitle SAF buttons and the new readiness-only MP4 check must be job-gated.
        self.assertEqual(s.count("enabled = canExport"), 3)
        for action in ('srtLauncher.launch(', 'vttLauncher.launch(',
                       'viewModel.requestVideoBurnInCheck(jobId)'):
            start = s.index(action)
            end = s.index("modifier = Modifier.weight(1f)", start)
            self.assertIn("enabled = canExport", s[start:end])
        # Scope the contract to each subtitle launcher, not the total number of
        # guards in the entire screen: additional exports must also be job-gated.
        for launcher, next_marker in (("val srtLauncher =", "val vttLauncher ="),
                                      ("val vttLauncher =", "    LazyColumn(")):
            block = s[s.index(launcher):s.index(next_marker, s.index(launcher))]
            self.assertIn("viewModel.activeJobId.value == jobId", block)
            self.assertIn("viewModel.activeJobEntity.value?.jobId == jobId", block)
            self.assertLess(block.index("viewModel.activeJobEntity.value?.jobId == jobId"),
                            block.index("viewModel.exportSubtitles("))
        self.assertNotIn('launch("transvibe.srt")', s)
        self.assertNotIn('launch("transvibe.vtt")', s)

    def test_evidence_launcher_is_independently_job_gated(self):
        s = (ROOT / "presentation/screens/ResultsEditorScreen.kt").read_text()
        block = s[s.index("val evidenceLauncher ="):s.index("val srtLauncher =")]
        for guard in ("uri != null", "!evidenceBusy",
                      "viewModel.activeJobId.value == jobId",
                      "viewModel.activeJobEntity.value?.jobId == jobId"):
            self.assertLess(block.index(guard), block.index("viewModel.exportFieldEvidence(jobId, uri)"))
        self.assertIn('CreateDocument("application/json")', block)
        self.assertIn('exportMedia?.state == "COMPLETED"', s)
        self.assertIn('exportMedia?.targetLanguageSetting == "ar"', s)

if __name__ == "__main__":
    unittest.main()
