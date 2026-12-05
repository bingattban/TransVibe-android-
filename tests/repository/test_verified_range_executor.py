"""Independent executor must not bypass validated range persistence."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[2] / "app/src/main/java/com/transvibe/app"

class VerifiedRangeExecutorContract(unittest.TestCase):
    def test_real_engine_and_translation_path_commit_only_after_validation(self):
        source = (ROOT / "processing/VerifiedRangeExecutor.kt").read_text()
        self.assertIn("SpeechWindowAdmission.plan(", source)
        self.assertIn("asr.transcribe(audio, job.sourceLanguageSetting).getOrThrow()", source)
        self.assertIn("pipeline.translateSegment(", source)
        self.assertIn("route.requiredPacks.forEach { acquirePack(it) }", source)
        self.assertIn("RANGE_ASR_EMPTY", source)
        self.assertIn("RANGE_SILENCE_UNVERIFIED", source)
        self.assertLess(source.index("RangeCommitPolicy.validate("), source.index("commit(job, range, segments.toList()"))
        self.assertIn("dao.commitVerifiedRange(", source)
        self.assertNotIn("saveLiveCoverage(", source)
        self.assertNotIn("advanceAsrCheckpoint(", source)

    def test_sequential_orchestrator_hands_off_exclusively(self):
        source = (ROOT / "processing/ProcessingOrchestrator.kt").read_text()
        self.assertIn("VerifiedRangeExecutor.withDao(", source)
        self.assertLess(source.index("producer.join()"), source.index("VerifiedRangeExecutor.withDao("))
        self.assertIn("decoder.streamDecodedPcm(mediaUri, trackIndex, resumeFromUs)", source)

if __name__ == "__main__":
    unittest.main()
