from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[2]
TRANSLATION = ROOT / "app/src/main/java/com/transvibe/app/translation"
MANAGER = TRANSLATION / "TranslationPackManager.kt"


class OfflinePackInventoryContract(unittest.TestCase):
    def test_unknown_inventory_does_not_publish_missing_packs(self):
        source = MANAGER.read_text(encoding="utf-8")
        refresh = source.split("suspend fun refreshInventory()", 1)[1].split("fun ensureCoreEnArOnFirstLaunch()", 1)[0]
        self.assertIn("readOfflinePackInventory", refresh)
        self.assertIn("?: return@withContext false", refresh)
        self.assertLess(refresh.index("return@withContext false"), refresh.index("_packs.update"))
        self.assertNotIn("emptySet()", refresh)

    def test_background_downloads_require_confirmed_inventory(self):
        source = MANAGER.read_text(encoding="utf-8")
        for start, end in [
            ("fun ensureCoreEnArOnFirstLaunch()", "suspend fun downloadPack("),
            ("fun retryPending()", "private fun isNetworkAvailable()"),
        ]:
            block = source.split(start, 1)[1].split(end, 1)[0]
            self.assertIn("if (!refreshInventory()) return@launch", block)
            self.assertLess(block.index("if (!refreshInventory())"), block.index("downloadPack("))

    def test_download_and_delete_propagate_cancellation(self):
        source = MANAGER.read_text(encoding="utf-8")
        for start, end in [
            ("suspend fun downloadPack(", "suspend fun deletePack("),
            ("suspend fun deletePack(", "fun retryPending()"),
        ]:
            block = source.split(start, 1)[1].split(end, 1)[0]
            self.assertIn("catch (ce: CancellationException)", block)
            self.assertIn("throw ce", block)


if __name__ == "__main__":
    unittest.main()
