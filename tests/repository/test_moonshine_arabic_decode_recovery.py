"""Bounded candidate recovery, never certify a blank audible decode."""
from pathlib import Path
import unittest
ROOT = Path(__file__).resolve().parents[2] / "app/src/main/java/com/transvibe/app"

class MoonshineArabicDecodeRecovery(unittest.TestCase):
    def test_arabic_engine_uses_policy_and_preserves_timestamps(self):
        engine = (ROOT / "asr/MoonshineArabicEngine.kt").read_text()
        for token in ("MoonshineArabicDecodePolicy.decode(", "recognizer.transcribe(samples, segment.sampleRateHz).getOrThrow().text",
                      "part.firstSample.toLong()", "part.endSample.toLong()", "minOf(segment.endUs",
                      "check(startUs < endUs)", "catch (ce: CancellationException)", "throw ce", "Result.failure(e)"):
            self.assertIn(token, engine)
        self.assertNotIn("if (text.isBlank()) emptyList()", engine)

    def test_bounded_retry_and_strict_commit_path(self):
        policy = (ROOT / "asr/MoonshineArabicDecodePolicy.kt").read_text()
        for token in ("MAX_CHUNK_MS = 8_000L", "decodePart(first, mid, false)", "decodePart(mid, end, false)",
                      "samples[it] == 0f", "ASR_MOONSHINE_AR_EMPTY_RESULT:", "currentCoroutineContext().ensureActive()"):
            self.assertIn(token, policy)
        orchestrator = (ROOT / "processing/ProcessingOrchestrator.kt").read_text()
        self.assertLess(orchestrator.index("asrEngine.transcribe(seg, sourceLang).getOrThrow()"),
                        orchestrator.index("transcriptDao.commitAsrSegment("))
        ui = (ROOT / "presentation/screens/ProcessingScreen.kt").read_text()
        self.assertIn('contains("ASR_MOONSHINE_AR_EMPTY_RESULT")', ui)

if __name__ == "__main__":
    unittest.main()
