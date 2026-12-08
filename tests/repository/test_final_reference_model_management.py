"""Final archive's compact model sheet and integrated pack tab; structural checks."""
from pathlib import Path
import unittest

UI = Path(__file__).resolve().parents[2] / "app/src/main/java/com/transvibe/app/presentation"

class FinalReferenceModelManagement(unittest.TestCase):
    def test_sheet_header_matches_reference_without_duplicate_full_screen_action(self):
        details = (UI / "screens/ModelDetailsScreen.kt").read_text(encoding="utf-8")
        for token in ("if (inSheet)", "Modifier.fillMaxWidth().navigationBarsPadding()",
                      "PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 24.dp)",
                      "style = MaterialTheme.typography.titleLarge",
                      "label = localizedModelStatus(status, isArabic)",
                      "if (!inSheet) Row(", 'if (!inSheet) DetailRow('):
            self.assertIn(token, details)
        self.assertNotIn("Open full details", details)
        self.assertIn("viewModel.deleteModel(modelId)", details)
        self.assertIn("confirmDelete = false", details)

    def test_pack_entry_uses_library_tab_and_preserves_return(self):
        nav = (UI / "navigation/TransVibeNavGraph.kt").read_text(encoding="utf-8")
        library = (UI / "screens/ModelLibraryScreen.kt").read_text(encoding="utf-8")
        route = nav.split("composable(Routes.TRANSLATION_PACKS) {", 1)[1].split("composable(Routes.PICKER)", 1)[0]
        for token in ("ModelLibraryScreen(", "initialSection = 3", "showBack = true",
                      "onBack = { navController.popBackStack() }"):
            self.assertIn(token, route)
        self.assertIn("mutableIntStateOf(initialSection)", library)
        self.assertIn("TranslationPacksListContent(", library)
        self.assertIn("Routes.MODEL_DETAILS,", nav)
        self.assertIn("ModelDetailsScreen(", nav)
        self.assertIn("onClick = onBack", library)

if __name__ == "__main__":
    unittest.main()
