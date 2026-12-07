"""Source regression contracts for explicit home-only model activation."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[2]
UI = ROOT / "app/src/main/java/com/transvibe/app/presentation"

class ManualModelActivationTest(unittest.TestCase):
    def test_only_home_activates_installed_model(self):
        home = (UI / "screens/HomeScreen.kt").read_text()
        library = (UI / "screens/ModelLibraryScreen.kt").read_text()
        setup = (UI / "screens/ProcessingSetupScreen.kt").read_text()
        vm = (UI / "TransVibeViewModel.kt").read_text()
        self.assertIn("ModelCatalog.ALL.filter { records[it.modelId]?.status == ModelStatus.READY }", home)
        self.assertIn("viewModel.selectModelFromHome(it)", home)
        self.assertNotIn("selectModel(", library)
        self.assertNotIn("selectModelFromHome(", library)
        self.assertNotIn("selectModelFromHome(", setup)
        self.assertIn("MutableStateFlow<String?>(null)", vm)
        self.assertIn("modelRecords.value[model.modelId]?.status != ModelStatus.READY", vm)
        self.assertIn("resumeJobId == null && (_manuallySelectedModelId.value", vm)
        self.assertIn("enabled = selectedReady", setup)
        self.assertIn("existing?.selectedModelId ?: requestedModel.modelId", vm)

    def test_owner_palette_and_shared_cards(self):
        theme = (UI / "theme/TransVibeTheme.kt").read_text()
        cards = (UI / "components/DesignSystem.kt").read_text()
        self.assertIn("val LightSurface = Color(0xFFEEF3F9)", theme)
        self.assertIn("val DarkSurface = Color(0xFF070B14)", theme)
        self.assertIn("val DarkOnSurfaceVariant = Color(0xFFB8C5D9)", theme)
        self.assertIn("CompositionLocalProvider(LocalContentColor provides scheme.onSurface)", cards)

if __name__ == "__main__":
    unittest.main()
