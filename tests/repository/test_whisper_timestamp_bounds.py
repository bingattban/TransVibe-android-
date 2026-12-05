from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[2]
ASR = ROOT / "app/src/main/java/com/transvibe/app/asr"


class WhisperTimestampBoundsContract(unittest.TestCase):
    def test_native_offsets_are_validated_before_transcript_creation(self):
        source = (ASR / "WhisperEngine.kt").read_text(encoding="utf-8")
        self.assertIn("rawSegments.mapIndexedNotNull", source)
        self.assertIn("WhisperTimestampBounds.clip(segment.startUs, segment.endUs, seg.startMs, seg.endMs)", source)
        self.assertIn("?: return@mapIndexedNotNull null", source)
        self.assertIn("startUs = bounds.first", source)
        self.assertIn("endUs = bounds.second", source)
        self.assertNotIn("absStartUs + 1000L", source)
        self.assertLess(source.index("WhisperTimestampBounds.clip("), source.index("TranscriptSegment("))


if __name__ == "__main__":
    unittest.main()
