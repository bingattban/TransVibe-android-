"""Decoder range safety; real codec behavior remains a device acceptance test."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[2] / "app/src/main/java/com/transvibe/app"

class PcmRangeDecode(unittest.TestCase):
    def test_sequential_resume_and_bounded_range_share_clipper(self):
        src = (ROOT / "media/MediaCodecAudioDecoder.kt").read_text()
        self.assertIn("streamDecodedRange(uri, trackIndex, startFromUs, null)", src)
        self.assertIn("MediaExtractor.SEEK_TO_PREVIOUS_SYNC", src)
        self.assertNotIn("MediaExtractor.SEEK_TO_CLOSEST_SYNC", src)
        self.assertIn("PcmRangeClipper.clip(frame, startFromUs, endExclusiveUs)", src)
        self.assertIn("if (clipped != null) {", src)
        self.assertIn("try { emit(clipped) } finally {", src)
        self.assertEqual(src.count("emit(clipped)"), 1)
        self.assertLess(src.index("if (clipped != null) {"), src.index("emit(clipped)"))
        self.assertIn("decoderStarted - emitWaitNs", src)
        self.assertNotIn("emit(frame)", src)
        self.assertIn("frame.ptsUs >= endExclusiveUs", src)
        self.assertLess(src.index("codec.releaseOutputBuffer(outIdx, false)"), src.index("} finally {\n            try { codec?.stop()"))
        self.assertIn("extractor.release()", src)

    def test_clipping_keeps_interleaved_channels_and_full_frames(self):
        src = (ROOT / "media/PcmRangeClipper.kt").read_text()
        self.assertIn("frame.pcm16.size % frame.channelCount == 0", src)
        self.assertIn("first * frame.channelCount, last * frame.channelCount", src)
        self.assertIn("if (first >= last) return null", src)
        self.assertIn("if (first == 0 && last == count) return frame", src)

if __name__ == "__main__":
    unittest.main()
