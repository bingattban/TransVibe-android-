"""Stage 11: bounded persistence and cancellation state recovery."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[2] / "app/src/main/java/com/transvibe/app/processing"

class RecoverableCheckpointContract(unittest.TestCase):
    def test_checkpoint_keeps_rows_until_write_and_rethrows_cancellation(self):
        src = (ROOT / "RecoverableCheckpoint.kt").read_text()
        self.assertIn("if (pending.size == batchSize) flush()", src)
        self.assertLess(src.index("write(pending.toList())"), src.index("pending.clear()"))
        self.assertIn("withContext(NonCancellable) { persist() }", src)
        self.assertIn("throw cancellation", src)

    def test_translation_flushes_before_success_and_on_cancellation(self):
        src = (ROOT / "ProcessingOrchestrator.kt").read_text()
        translation = src[src.index("suspend fun retranslateCachedTranscript"):src.index("suspend fun loadCuesForJob")]
        self.assertIn("RecoverableCheckpoint<TranslationEntity>(16)", translation)
        self.assertIn("transcriptDao.upsertTranslations(rows)", translation)
        self.assertIn("checkpoint.append(", translation)
        self.assertLess(translation.index("checkpoint.flush()\n            return Result.success(translatedCount)"),
                        translation.index("releaseIdleTranslators()"))
        self.assertIn("preserveCancellation(ce", translation)
        self.assertIn("checkpoint.flush()", translation[translation.index("preserveCancellation(ce"):])

    def test_cancelled_job_persists_recovery_state_in_protected_cleanup(self):
        src = (ROOT / "ProcessingOrchestrator.kt").read_text()
        cancel = src[src.index("outcome = PerformanceOutcome.CANCELLED"):src.index("} catch (t: Throwable)", src.index("outcome = PerformanceOutcome.CANCELLED"))]
        self.assertIn("preserveCancellation(ce", cancel)
        self.assertIn("JobState.INTERRUPTED_RECOVERABLE.name", cancel)
        self.assertIn("cur?.lastCheckpointUs ?: 0L", cancel)

if __name__ == "__main__":
    unittest.main()
