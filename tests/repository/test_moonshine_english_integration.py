"""Model candidate source contracts; physical phone acceptance is separate."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[2]
BASE = ROOT / "app/src/main/java/com/transvibe/app"

class MoonshineEnglishIntegration(unittest.TestCase):
    def test_reuses_existing_lifecycle_and_ui(self):
        life = (BASE / "models/ModelLifecycleManager.kt").read_text()
        details = (BASE / "presentation/screens/ModelDetailsScreen.kt").read_text()
        library = (BASE / "presentation/screens/ModelLibraryScreen.kt").read_text()
        self.assertIn("MoonshineEnglishAssets.installArchive(", life)
        self.assertIn("MoonshineEnglishSession.open(dir, 2)", life)
        self.assertIn("verifyAndActivateStaged(stageDir, stagedFile, expectedModel)", life)
        self.assertIn("viewModel.importModelFromSaf(uri, model)", details)
        self.assertIn("viewModel.downloadModelFromHttps(downloadUrl.trim(), model)", details)
        self.assertIn("ModelCatalog.MOONSHINE_TINY_EN_ID", details)
        self.assertIn("EngineType.SHERPA_MOONSHINE_EN", library)

    def test_external_model_only_and_pinned_abi(self):
        assets = (BASE / "models/MoonshineEnglishAssets.kt").read_text()
        bridge = (BASE / "nativebridge/MoonshineEnglishSession.kt").read_text()
        engine = (BASE / "asr/MoonshineEnglishEngine.kt").read_text()
        self.assertIn("107_600_538L", assets)
        self.assertIn("TarBz2SecurityValidator.extractSafely", assets)
        self.assertIn("getDeclaredConstructor(AssetManager::class.java, configClass)", bridge)
        self.assertIn('languageHint != "en"', engine)
        self.assertIn('val rec = session', engine)
        self.assertFalse(any(p.is_file() for p in (ROOT / "app/src/main").rglob("*.onnx")))
        self.assertFalse(any(p.is_file() for p in (ROOT / "app").rglob("*.tar.bz2")))

if __name__ == "__main__":
    unittest.main()
