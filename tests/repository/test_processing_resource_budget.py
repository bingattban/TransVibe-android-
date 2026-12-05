"""Stage 08: preserve model quality and ensure bounded cancellation-safe PCM allocation."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[2]
BASE = ROOT / "app/src/main/java/com/transvibe/app"

class ProcessingResources(unittest.TestCase):
    def test_queue_reserves_before_copy_and_releases_undelivered(self):
        src = (BASE / "processing/ProcessingOrchestrator.kt").read_text()
        queue = (BASE / "processing/PcmQueueBudget.kt").read_text()
        self.assertLess(src.index("pcmBudget.reserve(byteSize)"), src.index("pcm.copyOfRange(startSample, endSample)"))
        self.assertIn("onUndeliveredElement = { it.close() }", src)
        self.assertIn("channel.cancel()", src)
        self.assertIn("closed.compareAndSet(false, true)", queue)
        self.assertNotIn("delay(25L)", src)

    def test_thread_policy_is_job_local_and_thermal_yields(self):
        src = (BASE / "processing/ProcessingOrchestrator.kt").read_text()
        self.assertIn("configuredProfile.copy(defaultThreads = resourcePlan.threads)", src)
        self.assertEqual(src.count("thermalPacer.nextDelayMillis(resourceSnapshot().copy(thermalStatus = thermalStatus()))"), 2)
        self.assertIn("val thermalPacer = AdaptiveThermalPacer()", src)
        self.assertIn("if (cooling > 0L) delay(cooling)", src)
        self.assertIn("peakPcmBytes=", src)

if __name__ == "__main__":
    unittest.main()
