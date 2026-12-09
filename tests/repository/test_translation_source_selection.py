"""Consistent source selection and privacy-safe failure metadata."""
from pathlib import Path
import unittest
ROOT = Path(__file__).resolve().parents[2] / "app/src/main/java/com/transvibe/app"

class TranslationSourceSelectionContract(unittest.TestCase):
    def test_all_translation_and_range_validation_use_same_resolution(self):
        for name, token in [
            ("ProcessingOrchestrator", "TranslationSourceSelection.resolve(sourceLangHint, ent.detectedLanguage)"),
            ("VerifiedRangeExecutor", "TranslationSourceSelection.resolve(job.sourceLanguageSetting, segment.detectedLanguage)"),
            ("RangeCommitPolicy", "TranslationSourceSelection.resolve(job.sourceLanguageSetting, segment.detectedLanguage)")
        ]:
            s = (ROOT / "processing" / (name + ".kt")).read_text()
            self.assertIn(token, s)
            self.assertNotIn('detectedLanguage?.takeIf { it != "unknown"', s)

    def test_log_after_checkpoint_without_transcript_or_raw_exception(self):
        s = (ROOT / "processing/ProcessingOrchestrator.kt").read_text()
        start = s.index("if (!outcome.isFullyComplete)")
        failure = s[start:s.index("translatedCount++", start)]
        self.assertLess(failure.index("checkpoint.flush()"), failure.index("TranslationFailureDiagnostic.describe(outcome, route)"))
        self.assertIn("return Result.failure", failure)
        helper = (ROOT / "translation/TranslationFailureDiagnostic.kt").read_text()
        self.assertNotIn("outcome.finalArabic", helper)
        self.assertNotIn("outcome.englishIntermediate", helper)
        self.assertNotIn("outcome.segmentId", helper)
        self.assertIn("code(outcome.errorMessage)", helper)

if __name__ == "__main__":
    unittest.main()
