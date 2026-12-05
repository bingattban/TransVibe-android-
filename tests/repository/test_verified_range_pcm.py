"""Range PCM validation stays separate from subtitle publication and ASR commits."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[2] / "app/src/main/java/com/transvibe/app"

class VerifiedRangePcmContracts(unittest.TestCase):
    def test_range_reader_has_bounded_buffer_and_requires_actual_decoded_audio(self):
        source = (ROOT / "processing/VerifiedRangePcmReader.kt").read_text()
        self.assertIn("decoder.streamDecodedRange(uri, trackIndex, range.startUs, range.endUs)", source)
        self.assertIn("frames.buffer(0).collect", source)
        self.assertIn("FloatArray(ProcessingResourcePolicy.MAX_WINDOW_SAMPLES)", source)
        self.assertIn("mono.size <= pcm.size - used", source)
        self.assertIn("RANGE_PCM_DISCONTINUITY", source)
        self.assertIn("RANGE_PCM_INCOMPLETE", source)
        self.assertIn("RANGE_PCM_EMPTY", source)
        self.assertLess(source.index("RANGE_PCM_INCOMPLETE"),
                        source.index("VerifiedRangePcm(range, firstUs, pcm.copyOf(used))"))

    def test_reader_cannot_publish_subtitles_or_advance_checkpoint(self):
        source = (ROOT / "processing/VerifiedRangePcmReader.kt").read_text()
        orchestrator = (ROOT / "processing/ProcessingOrchestrator.kt").read_text()
        for forbidden in ("saveLiveCoverage(", "commitVerifiedRange(", "advanceAsrCheckpoint("):
            self.assertNotIn(forbidden, source)
        self.assertNotIn("VerifiedRangePcmReader.read(", orchestrator)
        self.assertIn("decoder.streamDecodedPcm(mediaUri, trackIndex, resumeFromUs)", orchestrator)

if __name__ == "__main__":
    unittest.main()
