"""Stage 15: check real result guards, eight-model coverage and acceptance boundaries."""
from pathlib import Path
import re
import unittest

ROOT = Path(__file__).resolve().parents[2]

class FinalAcceptanceGate(unittest.TestCase):
    def test_engine_result_is_checked_before_memo_or_completion(self):
        source = (ROOT / "app/src/main/java/com/transvibe/app/translation/TranslationPipeline.kt").read_text()
        for fragment in ("translated.segmentId != segmentId", "translated.sourceLanguage != source",
                         "translated.targetLanguage != target", "translated.translatedText.isBlank()",
                         "errorMessage == null && !finalArabic.isNullOrBlank()"):
            self.assertIn(fragment, source)
        self.assertLess(source.index("TRANSLATION_INVALID_RESULT"), source.index("memo.getOrCreate(key)"))

    def test_device_acceptance_lists_all_eight_manifest_models_without_approval_claim(self):
        manifest = (ROOT / "MODEL_MANIFEST.md").read_text()
        protocol = (ROOT / "docs/FINAL_DEVICE_ACCEPTANCE_AR.md").read_text()
        model_ids = re.findall(r"^\| `([^`]+)` \|", manifest, re.M)
        self.assertEqual(len(model_ids), 8)
        for model in model_ids:
            self.assertIn(f"`{model}`", protocol)
        self.assertIn("DEVICE_ACCEPTANCE=PENDING", protocol)
        self.assertIn("OWNER_APPROVAL=PENDING", protocol)

    def test_signed_artifacts_follow_all_automated_gates(self):
        source = (ROOT / ".github/workflows/android-ci.yml").read_text()
        self.assertIn("needs: [source-gate, unit-tests, native-compat", source)
        self.assertIn("assemblePreview", source)
        self.assertIn("assembleRelease", source)
        self.assertIn("TransVibe-CodeOnTheGo-source.zip", source)
        self.assertIn("gh pr merge", source)
        self.assertIn("--match-head-commit", source)

if __name__ == "__main__":
    unittest.main()
