"""Stage 09: preserve offline route, bounded cache and cleanup contracts."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[2] / "app/src/main/java/com/transvibe/app"

class TranslationEfficiency(unittest.TestCase):
    def test_memo_is_bounded_job_local_and_after_pack_gate(self):
        src = (ROOT / "translation/TranslationPipeline.kt").read_text()
        self.assertIn("BoundedTranslationCache<MemoKey, String>(128)", src)
        self.assertIn("MemoKey(source, target, text)", src)
        self.assertLess(src.index("readyPairs.add(pair)"), src.index("memo.get(key)"))
        self.assertIn("result.getOrNull()", src)
        self.assertIn("text.length <= 2048", src)
        self.assertIn("output.length <= 2048", src)

    def test_two_clients_serialized_and_released_before_pack_leases(self):
        engine = (ROOT / "translation/MlKitTranslationEngine.kt").read_text()
        job = (ROOT / "processing/ProcessingOrchestrator.kt").read_text()
        self.assertIn("BoundedTranslationCache<Pair<String, String>, Translator>(2)", engine)
        self.assertIn("mutex.withLock", engine)
        self.assertIn("translators.getOrCreate(pair)", engine)
        self.assertIn("withContext(NonCancellable)", job)
        self.assertLess(job.index("releaseIdleTranslators()"), job.index("leasedPacks.forEach"))
        self.assertIn("pipeline.cacheHits", job)

if __name__ == "__main__":
    unittest.main()
