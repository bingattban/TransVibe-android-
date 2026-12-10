"""Stage 13: shared engine serialization and service ownership."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[2] / "app/src/main/java/com/transvibe/app"

class ProcessingOperationGateContract(unittest.TestCase):
    def test_orchestrator_gates_full_job_and_manual_translation_without_nested_lock(self):
        source = (ROOT / "processing/ProcessingOrchestrator.kt").read_text()
        self.assertEqual(source.count("= operationGate.run {"), 2)
        self.assertIn("runJobLocked(mediaUri,", source)
        self.assertIn("translateCachedTranscriptLocked(jobId, sourceLang, targetLang, reuseSaved = true)", source)
        self.assertIn("translateCachedTranscriptLocked(jobId, sourceLangHint, targetLang, reuseSaved, onSegmentDone = onSegmentDone)", source)

    def test_replacement_and_cancel_are_owner_scoped(self):
        source = (ROOT / "platform/TransVibeProcessingService.kt").read_text()
        for marker in ("Dispatchers.Main.immediate", "CoroutineStart.UNDISPATCHED",
                       "previous?.cancel()", "previous?.join()", "withContext(Dispatchers.Default)",
                       "ownership.finish(token)?.let", "stopSelf(latestId)", "ownership.invalidate()"):
            self.assertIn(marker, source)
        self.assertLess(source.index("ownership.start(startId)"), source.index("previous?.cancel()"))
        self.assertLess(source.index("releaseWakeLock()"), source.index("wakeLock = pm.newWakeLock"))
        # The diagnostic classifier returns allowlisted codes, never raw messages.
        # Allow only the exact structured code field, not arbitrary message use.
        safe_field = 'code=${RuntimeDiagnostics.failureCode(err.message)}'
        self.assertEqual(source.count(safe_field), 1)
        self.assertNotIn("err.message", source.replace(safe_field, "", 1))

if __name__ == "__main__":
    unittest.main()
