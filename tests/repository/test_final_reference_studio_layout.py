"""Final archive studio layout; preserve saved/live and export gates."""
from pathlib import Path
import unittest

UI = Path(__file__).resolve().parents[2] / "app/src/main/java/com/transvibe/app/presentation/screens"

class FinalReferenceStudioLayout(unittest.TestCase):
    def test_compact_header_and_equal_width_workspace_tabs(self):
        s = (UI / "PlayerPreviewScreen.kt").read_text(encoding="utf-8")
        header = s.split("// Final reference: compact single-line studio header.", 1)[1].split("// One player and one subtitle overlay", 1)[0]
        self.assertIn("if (!isFullscreen)", header)
        self.assertEqual(header.count("maxLines = 1"), 2)
        self.assertIn("onClick = onBack", header)
        self.assertIn("onClick = { isFullscreen = true; revealControls() }", header)
        tabs = s.split("// Equal-width workspace tabs", 1)[1].split("Box(modifier = Modifier.weight(1f))", 1)[0]
        self.assertIn("SegmentedPillSelector(", tabs)
        self.assertIn("options = if (liveMode)", tabs)
        self.assertIn('else "Export"', tabs)
        self.assertNotIn("ScrollablePillTabs(", tabs)
        self.assertIn("activeTab == 2 && !liveMode", s)

    def test_reference_export_cards_use_actual_metadata_and_keep_gates(self):
        s = (UI / "PlayerPreviewScreen.kt").read_text(encoding="utf-8")
        export = s.split("private fun StudioExportAndDetailsTab(", 1)[1]
        self.assertEqual(export.count("StudioBentoMetricCard("), 5)
        for token in ("value = cuesCount.toString()", "value = meta.actualEngineId",
                      "value = meta.actualModelId", "meta.modelSha256?.take(12)",
                      'else "Unavailable"', "CheckboxDefaults.colors(",
                      "clickable(enabled = canExport)", "jobMeta?.takeIf { it.jobId == jobId }",
                      'PreviewMp4ExportPanel(jobId, viewModel, isArabic, canExport && exportMedia?.state == "COMPLETED")',
                      "SubtitleExportFileName.fromMediaTitle"):
            self.assertIn(token, export)

    def test_processing_retains_reference_ring_and_truthful_failure_diagnostics(self):
        s = (UI / "ProcessingScreen.kt").read_text(encoding="utf-8")
        for token in ("OverallProgressRingCard(", "Modifier.size(86.dp)", "PipelineTimelineCard(",
                      "TranslationPackPreflight.FAILED_STAGE", "TRANSLATION_PACK_MISSING",
                      "Translation continues independently after audio reaches 100%",
                      "it.jobId == jobId && it.running && it.canPlay(0L)"):
            self.assertIn(token, s)

if __name__ == "__main__":
    unittest.main()
