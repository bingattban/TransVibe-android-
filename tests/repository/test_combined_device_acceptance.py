"""Regression contracts for the unified final device campaign, not device evidence."""
import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
APP = ROOT / "app/src/main/java/com/transvibe/app"

class CombinedDeviceAcceptanceContract(unittest.TestCase):
    def test_benchmark_bounds_decode_and_rejects_empty_inference(self):
        source = (APP / "presentation/TransVibeViewModel.kt").read_text(encoding="utf-8")
        start = source.index("fun runTinyBenchmarkStudy(")
        benchmark = source[start:source.index("fun refreshCacheSize(", start)]
        self.assertIn("benchmarkMutex.tryLock()", benchmark)
        self.assertIn("_benchmarkSummaries.value = emptyList()", benchmark)
        self.assertIn("collectBenchmarkPcm(", benchmark)
        self.assertIn("BENCHMARK_EMPTY_ASR", benchmark)
        self.assertLess(benchmark.index("BENCHMARK_EMPTY_ASR"), benchmark.index("records.add("))
        self.assertLess(benchmark.index("acquireLease("), benchmark.index("engine.open("))
        self.assertIn("releaseLease(", benchmark)
        self.assertIn("benchmarkMutex.unlock()", benchmark)
        self.assertIn("catch (ce: kotlinx.coroutines.CancellationException)", benchmark)
        self.assertNotIn("ArrayList<Float>", benchmark)

    def test_unified_campaign_preserves_all_models_and_acceptance_gates(self):
        manifest = (ROOT / "MODEL_MANIFEST.md").read_text(encoding="utf-8")
        campaign = (ROOT / "docs/COMBINED_DEVICE_ACCEPTANCE_AR.md").read_text(encoding="utf-8")
        models = re.findall(r"^\| `([^`]+)` \|", manifest, re.M)
        self.assertEqual(len(models), 8)
        for model in models:
            self.assertRegex(campaign, r"(?m)^\| " + re.escape(model) + r" \|.*\| PENDING \|$")
        for marker in ("DEVICE_ACCEPTANCE=PENDING", "OWNER_APPROVAL=PENDING",
                       "WHISPER_NATIVE_AUDIT_AR.md", "PROGRESSIVE_DEVICE_ACCEPTANCE_AR.md",
                       "FINAL_DEVICE_ACCEPTANCE_AR.md", "FAIL/BLOCKED/PENDING"):
            self.assertIn(marker, campaign)

if __name__ == "__main__":
    unittest.main()
