from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[2] / "app/src/main/java/com/transvibe/app"

class TranslationPackPreflightContract(unittest.TestCase):
    def test_new_jobs_check_before_expensive_model_open(self):
        s = (ROOT / "processing/ProcessingOrchestrator.kt").read_text()
        i = s.index("TranslationPackPreflight.check(")
        self.assertIn("telemetry.measure(PerformanceStage.PACK_PREFLIGHT)", s[i-150:i])
        self.assertLess(i, s.index("asrEngine.open(model, installedPath, profile)"))
        self.assertIn("if (existing == null)", s[i-200:i])
        self.assertIn("translationEngine::isPackInstalled", s[i:i+200])
        self.assertIn("return Result.failure(error)", s[i:s.index("asrEngine.open(model, installedPath, profile)")])
        self.assertIn("TranslationPackPreflight.FAILED_STAGE", s)

    def test_auto_not_guessed_and_runtime_still_rechecks(self):
        p = (ROOT / "translation/TranslationPackPreflight.kt").read_text()
        self.assertIn('known in setOf("", "auto", "unknown")', p)
        self.assertIn("withTimeoutOrNull(TIMEOUT_MS)", p)
        self.assertIn("throw ce", p)
        self.assertNotIn("downloadPack(", p)
        actual = (ROOT / "translation/TranslationPipeline.kt").read_text()
        self.assertIn("engine.isPackInstalled(source, target)", actual)
        ui = (ROOT / "presentation/screens/ProcessingScreen.kt").read_text()
        self.assertIn("p.stageLabel == TranslationPackPreflight.FAILED_STAGE", ui)
        self.assertIn("progress.stageLabel == TranslationPackPreflight.FAILED_STAGE", ui)

if __name__ == "__main__":
    unittest.main()
