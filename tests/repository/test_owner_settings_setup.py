"""Owner setup/settings staged integration contracts."""
from pathlib import Path
import unittest

UI = Path(__file__).resolve().parents[2] / "app/src/main/java/com/transvibe/app/presentation"

class OwnerSettingsSetup(unittest.TestCase):
    def test_settings_preserve_preferences_and_diagnostics(self):
        s = (UI / "screens/SettingsScreen.kt").read_text(encoding="utf-8")
        for token in ("Language & Theme", "viewModel.setUiLanguage(it)", "viewModel.setThemeMode(it)",
                      "ModelCatalog.ALL.size", "onClick = onOpenModels", "onClick = onOpenTranslationPacks",
                      "viewModel.clearAppCache(app)", "viewModel.buildRedactedDiagnosticText()",
                      "if (BuildConfig.ENABLE_BENCHMARK_PANEL)", "onClick = onBenchmark"):
            self.assertIn(token, s)

    def test_setup_media_audio_and_stale_selection_guard(self):
        s = (UI / "screens/ProcessingSetupScreen.kt").read_text(encoding="utf-8")
        for token in ("rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument())",
                      "requestedMediaUri = uri.toString()", "viewModel.inspectSelectedVideo(app, uri)",
                      "requestedMediaUri == media.uriString", "media.audioTracks.any { it.trackIndex == selectedTrack }",
                      'pickerLauncher.launch(arrayOf("video/*", "audio/*"))', "viewModel.selectAudioTrack(track.trackIndex)",
                      "enabled = mediaReady && selectedReady && languageReady",
                      "mediaReady && selectedReady && languageReady && viewModel.startProcessing(app, sourceLang, targetLang)",
                      "viewModel.selectModel(it)", "onClick = onOpenTranslationPacks"):
            self.assertIn(token, s)

    def test_navigation_keeps_existing_picker_and_benchmark(self):
        s = (UI / "navigation/TransVibeNavGraph.kt").read_text(encoding="utf-8")
        for token in ("composable(Routes.PICKER)", "composable(Routes.BENCHMARK)",
                      "onBenchmark = { navController.navigate(Routes.BENCHMARK) }",
                      "composable(Routes.SETUP)"):
            self.assertIn(token, s)
        self.assertEqual(s.count("onBenchmark = { navController.navigate(Routes.BENCHMARK) }"), 2)

if __name__ == "__main__":
    unittest.main()
