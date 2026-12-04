"""Startup latency and ordered coverage: no claim of measured device speed."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[2] / "app/src/main/java/com/transvibe/app"

class ProgressiveStartup(unittest.TestCase):
    def test_window_barrier_is_enqueued_after_all_speech_and_includes_silence(self):
        src = (ROOT / "processing/ProcessingOrchestrator.kt").read_text()
        dispatch = src[src.index("private suspend fun dispatchVadSlicedSegments"):src.index("suspend fun retranslateCachedTranscript")]
        self.assertNotIn("if (decision.regions.isEmpty()) return", dispatch)
        self.assertLess(dispatch.index("channel.send(ProgressiveWindowItem.Speech(seg))"),
                        dispatch.index("channel.send(ProgressiveWindowItem.WindowEnd"))
        self.assertIn("onUndeliveredElement = { it.close() }", src)

    def test_live_prefix_published_only_by_ordered_barrier_after_batch_success(self):
        src = (ROOT / "processing/ProcessingOrchestrator.kt").read_text()
        consumer = src[src.index("val consumer = launch"):src.index("producer.join()")]
        self.assertEqual(consumer.count(".advance("), 1)
        self.assertIn("if (item is ProgressiveWindowItem.WindowEnd)", consumer)
        self.assertIn("if (progressiveAvailable)", consumer)
        self.assertIn("windowHasCues = windowHasCues || entities.any", consumer)
        self.assertIn("progressiveAvailable = false", consumer)
        self.assertIn("telemetry.recordFirstPlayable()", consumer)

if __name__ == "__main__":
    unittest.main()
