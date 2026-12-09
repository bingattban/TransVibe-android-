"""Reference studio entry, compact live status, and VAD style; structural contracts."""
from pathlib import Path
import unittest

UI = Path(__file__).resolve().parents[2] / "app/src/main/java/com/transvibe/app/presentation"

class FinalReferenceStudioEntry(unittest.TestCase):
    def test_home_history_processing_and_notification_open_studio(self):
        nav = (UI / "navigation/TransVibeNavGraph.kt").read_text(encoding="utf-8")
        self.assertIn('"player/$initialNotificationJobId"', nav)
        for route in ("HOME", "HISTORY"):
            section = nav.split(f"composable(Routes.{route}) {{", 1)[1].split("                composable(", 1)[0]
            self.assertIn('navController.navigate("player/$jobId")', section)
            self.assertNotIn('navController.navigate("results/$jobId")', section)
        processing = nav.split("onOpenResults = { jobId ->", 1)[1].split("onWatchVideo =", 1)[0]
        self.assertIn('navController.navigate("player/$jobId")', processing)
        self.assertIn("popUpTo(Routes.HOME)", processing)
        self.assertIn('navController.navigate("watch/$jobId")', nav)
        self.assertIn("Routes.RESULTS,", nav)
        self.assertIn('onOpenResultsEditor = { navController.navigate("results/$previewJobId")', nav)
        self.assertIn('previous.arguments?.getString("jobId") == jobId', nav)

    def test_studio_editor_is_saved_only_and_job_guarded(self):
        s = (UI / "screens/PlayerPreviewScreen.kt").read_text(encoding="utf-8")
        self.assertIn("activeTab == 2 && !liveMode", s)
        self.assertIn("{ player.pause(); openEditor() }", s)
        self.assertIn("onOpenResultsEditor?.let { openEditor ->", s)
        self.assertIn("viewModel.activeJobId.value == jobId &&", s)
        self.assertIn("viewModel.activeJobEntity.value?.jobId == jobId) openEditor()", s)
        editor = (UI / "screens/ResultsEditorScreen.kt").read_text(encoding="utf-8")
        self.assertIn('viewModel.retranslateActiveJob("ar")', editor)
        self.assertIn("viewModel.undoCueEdit()", editor)

    def test_compact_live_card_preserves_coverage_and_actions(self):
        s = (UI / "screens/PlayerPreviewScreen.kt").read_text(encoding="utf-8")
        card = s.split("// Reference compact live status card", 1)[1].split("// Equal-width workspace tabs", 1)[0]
        for marker in ("GlassCard {", "pendingSeekMs != null || waitingForSubtitles",
                       'matchingLive?.verifiedIntervals', 'ProgressiveSeekPolicy.aheadMs',
                       "pendingSeekMs?.let { requested ->", "pendingSeekMs = null",
                       "wantsPlayback = false", "waitingForSubtitles = false",
                       "player.pause()", "retryPage++", "Cancel automatic resume"):
            self.assertIn(marker, card)

    def test_vad_style_keeps_real_install_actions(self):
        s = (UI / "screens/ModelLibraryScreen.kt").read_text(encoding="utf-8")
        self.assertIn("val vadScheme = MaterialTheme.colorScheme", s)
        self.assertIn("color = if (vadInstalled) LocalStatusColors.current.ready else vadScheme.onSurfaceVariant", s)
        self.assertIn("viewModel.installVadModel(null)", s)
        self.assertIn('vadPicker.launch(arrayOf("*/*"))', s)

if __name__ == "__main__":
    unittest.main()
