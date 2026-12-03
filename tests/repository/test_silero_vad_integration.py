"""Structural VAD safeguards; JVM fixtures do not prove ARM64 inference."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[2]
BASE = ROOT / "app/src/main/java/com/transvibe/app"

class SileroIntegration(unittest.TestCase):
    def test_pinned_external_model_and_native_smoke(self):
        store = (BASE / "media/SileroVadModelStore.kt").read_text()
        engine = (BASE / "media/SileroVadEngine.kt").read_text()
        self.assertIn('643_854L', store)
        self.assertIn('9e2449e1087496d8d4caba907f23e0bd3f78d91fa552479bb9c23ac09cbb1fd6', store)
        self.assertLess(store.index('require(verifyFile(staged))'), store.index('smokeTest(staged)'))
        self.assertLess(store.index('smokeTest(staged)'), store.index('Files.move(staged.toPath()'))
        self.assertIn('getDeclaredConstructor(AssetManager::class.java, vadCfgCls)', engine)
        self.assertIn('getMethod("flush")', engine)
        self.assertIn('getMethod("reset")', engine)
        self.assertIn('detectEnergyRegions(', engine)
        self.assertFalse(any((ROOT / "app/src/main").rglob("*.onnx")))

    def test_optional_ui_and_job_resource_cleanup(self):
        ui = (BASE / "presentation/screens/ModelLibraryScreen.kt").read_text()
        vm = (BASE / "presentation/TransVibeViewModel.kt").read_text()
        orchestrator = (BASE / "processing/ProcessingOrchestrator.kt").read_text()
        self.assertIn('viewModel.installVadModel(null)', ui)
        self.assertIn('ActivityResultContracts.OpenDocument()', ui)
        self.assertIn('container.vadEngine.installModel(uri)', vm)
        self.assertIn('vadEngine.close()', orchestrator)

if __name__ == "__main__":
    unittest.main()
