"""Owner archive model-management UI: shared controls without deleting existing routes."""
from pathlib import Path
import unittest

UI = Path(__file__).resolve().parents[2] / "app/src/main/java/com/transvibe/app/presentation/screens"

class OwnerModelManagement(unittest.TestCase):
    def test_library_sheet_and_compatible_full_screen(self):
        s = (UI / "ModelLibraryScreen.kt").read_text(encoding="utf-8")
        for token in ("ModelCatalog.ALL.size", "ModalBottomSheet(", "skipPartiallyExpanded = true",
                      "rememberSaveable { mutableStateOf<String?>(null) }", "ModelDetailsSheetContent(",
                      "onDismiss = { inspectedModelId = null }", "mutableIntStateOf(initialSection)",
                      "records[it.modelId]?.status == ModelStatus.READY", "viewModel.selectModel(it)",
                      "viewModel.refreshTranslationPacks()", "viewModel.refreshVadModel()",
                      "viewModel.installVadModel(null)", "TranslationPacksListContent("):
            self.assertIn(token, s)

    def test_sheet_reuses_existing_model_lifecycle(self):
        s = (UI / "ModelDetailsScreen.kt").read_text(encoding="utf-8")
        for token in ("fun ModelDetailsSheetContent(", "fun ModelDetailsScreen(", "inSheet = true",
                      "onBack = onDismiss", "viewModel.importModelFromSaf(uri, model)",
                      "viewModel.exportModelToSaf(model, uri)", "viewModel.downloadModelFromHttps(downloadUrl.trim(), model)",
                      "viewModel.verifyModel(model)", "viewModel.cancelModelTransfer()", "viewModel.deleteModel(modelId)",
                      "confirmDelete = false", "rec?.localSha256", "containerColor = scheme.surfaceContainerHigh"):
            self.assertIn(token, s)

    def test_pack_list_keeps_standalone_compatibility_and_error_visibility(self):
        s = (UI / "TranslationPacksScreen.kt").read_text(encoding="utf-8")
        for token in ("fun TranslationPacksScreen(", "fun TranslationPacksListContent(",
                      "leading = {", "color = scheme.onPrimaryContainer", "pack.lastError?.let",
                      "viewModel.refreshTranslationPacks()", "onDownload(pack.code)", "onDelete(pack.code)",
                      "enabled = pack.state != PackTransferState.DOWNLOADING"):
            self.assertIn(token, s)

if __name__ == "__main__":
    unittest.main()
