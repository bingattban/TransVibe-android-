"""Whole-phrase reconciliation keeps the saved translation identity and next cue."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[2] / "app/src/main/java/com/transvibe/app"

class BoundaryDuplicateContract(unittest.TestCase):
    def test_duplicate_recovery_does_not_rewrite_text_or_next_cue(self):
        s = (ROOT / "media/BoundaryReconciler.kt").read_text()
        policy = (ROOT / "media/BoundaryDuplicatePolicy.kt").read_text()
        self.assertIn("BoundaryDuplicatePolicy.isDuplicate(previous, seg, overlapUs)", s)
        self.assertIn("maxOf(prev.endUs, minOf(endUs, nextStart))", s)
        self.assertIn("prev.copy(endUs = safeEnd)", s)
        self.assertIn("previous.sourceIndex == current.sourceIndex", policy)
        self.assertIn("previous.modelId != current.modelId", policy)
        self.assertIn("first.contains(' ') && first == second", policy)

    def test_both_live_and_final_read_paths_reconcile_and_retain_translation_lookup(self):
        s = (ROOT / "processing/ProcessingOrchestrator.kt").read_text()
        self.assertEqual(s.count("BoundaryReconciler.reconcile(mapped, job.durationUs)"), 2)
        self.assertIn("translationById[cue.sourceSegmentIds.firstOrNull()]", s)
        self.assertIn("val segId = cue.sourceSegmentIds.firstOrNull()", s)

if __name__ == "__main__":
    unittest.main()
