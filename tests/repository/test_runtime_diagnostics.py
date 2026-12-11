"""Local diagnostic feature contracts, not physical-device acceptance."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[2] / "app/src/main/java/com/transvibe/app"

class RuntimeDiagnosticsContract(unittest.TestCase):
    def test_persistence_private_and_bounded(self):
        s = (ROOT / "diagnostics/RuntimeLogStore.kt").read_text()
        facade = (ROOT / "diagnostics/RuntimeDiagnostics.kt").read_text()
        for token in ("1024 * 1024", "@Synchronized", "current.renameTo(previous)", "fieldsPattern.matches(fields)", "detailedOnly && !detailed()"):
            self.assertIn(token, s)
        self.assertIn("historyTruncated()", facade)
        self.assertIn("Older diagnostic events were discarded", facade)
        self.assertIn("app.noBackupFilesDir", facade)
        self.assertNotIn("Runtime.getRuntime().exec", facade)
        self.assertIn("catch (_: Exception)", facade)

    def test_controls_export_share_clear_and_detail(self):
        settings = (ROOT / "presentation/screens/SettingsScreen.kt").read_text()
        ui = (ROOT / "presentation/screens/RuntimeDiagnosticsControls.kt").read_text()
        self.assertIn("RuntimeDiagnosticsControls(isArabic)", settings)
        for token in ('CreateDocument("text/plain")', "FileProvider.getUriForFile", "FLAG_GRANT_READ_URI_PERMISSION",
                      "Intent.createChooser", 'File.createTempFile("TransVibe_logs_", ".txt", directory)',
                      "clearRuntimeShareCache(context.cacheDir)", "RuntimeDiagnostics.clear()", "RuntimeDiagnostics.setDetailed(enabled)",
                      "confirmClear = true", "Dispatchers.IO", 'report.takeLast(32_000)'):
            self.assertIn(token, ui)

    def test_real_pipeline_events_not_raw_logcat(self):
        orch = (ROOT / "processing/ProcessingOrchestrator.kt").read_text()
        service = (ROOT / "platform/TransVibeProcessingService.kt").read_text()
        moon = (ROOT / "asr/MoonshineArabicEngine.kt").read_text()
        for marker in ("ASR_INPUT", "ASR_RESULT", "ASR_SUMMARY", "TRANSLATION_FAILURE", "TRANSLATION_SUMMARY", "PROCESS_END"):
            self.assertIn("RuntimeEvent." + marker, orch)
        self.assertIn("RuntimeEvent.PROCESS_START", service)
        self.assertIn("RuntimeEvent.PROCESS_FAILURE", service)
        self.assertIn("RuntimeDiagnostics.failureCode(err.message)", service)
        self.assertIn("RuntimeEvent.MOONSHINE_RETRY", moon)
        self.assertIn("RuntimeEvent.MOONSHINE_FAILURE", moon)
        self.assertIn("TranslationFailureDiagnostic.describe(outcome, route)", orch)

if __name__ == "__main__":
    unittest.main()
