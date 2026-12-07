"""Staged player studio integration; retain coverage-aware playback."""
from pathlib import Path
import unittest

UI = Path(__file__).resolve().parents[2] / "app/src/main/java/com/transvibe/app/presentation/screens/PlayerPreviewScreen.kt"

class OwnerPlayerStudio(unittest.TestCase):
    def test_saved_style_hydration_and_debounced_write(self):
        s = UI.read_text(encoding="utf-8")
        for token in ("viewModel.preferences.collectAsState(initial = null)", "if (!prefsHydrated)",
                      "p.subtitleDisplayMode", "p.subtitleFontSizeSp", "p.subtitleBackgroundStyle",
                      "p.subtitleBackgroundOpacity", "p.subtitleTextColor", "p.subtitleAlignment",
                      "p.subtitleVerticalPosition", "delay(250L)", "viewModel.saveSubtitleStyle("):
            self.assertIn(token, s)

    def test_search_does_not_change_live_seek_or_enable_live_editing(self):
        s = UI.read_text(encoding="utf-8")
        for token in ("remember(cues, searchQuery)", "it.effectiveOriginal.contains(q, ignoreCase = true)",
                      "it.effectiveTranslation.orEmpty().contains(q, ignoreCase = true)",
                      "items(visibleCues, key = { it.cueId })", "canEdit = !liveMode",
                      "enabled = canEdit", "if (liveMode) requestLiveSeek(it.startUs / 1000L)",
                      "ProgressiveSeekPolicy.canUsePage(", "useController = !liveMode"):
            self.assertIn(token, s)

    def test_export_saved_job_only_and_original_filename(self):
        s = UI.read_text(encoding="utf-8")
        for token in ("activeTab == 2 && !liveMode", "jobMeta?.takeIf { it.jobId == jobId }",
                      "activeJobId == jobId && cuesCount > 0",
                      "SubtitleExportFileName.fromMediaTitle(it.mediaTitle, asVtt = false)",
                      "SubtitleExportFileName.fromMediaTitle(it.mediaTitle, asVtt = true)",
                      "viewModel.activeJobEntity.value?.jobId == jobId",
                      "viewModel.activeCues.value.isNotEmpty()", "viewModel.exportSubtitles(uri, asVtt = false",
                      "viewModel.exportSubtitles(uri, asVtt = true"):
            self.assertIn(token, s)
        self.assertNotIn("showSnackbar(", s)

if __name__ == "__main__":
    unittest.main()
