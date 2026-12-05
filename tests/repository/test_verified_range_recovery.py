"""Recovery never lets the sequential path erase independent receipts."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[2] / "app/src/main/java/com/transvibe/app"

class VerifiedRangeRecoveryContracts(unittest.TestCase):
    def test_snapshot_and_recovery_precede_scheduling(self):
        dao = (ROOT / "persistence/Daos.kt").read_text()
        loop = (ROOT / "processing/VerifiedRangeWorkLoop.kt").read_text()
        policy = (ROOT / "processing/VerifiedRangeRecovery.kt").read_text()
        self.assertIn("@androidx.room.Transaction\n    suspend fun readRangeRecoverySnapshot", dao)
        self.assertIn("getVerifiedRanges(jobId)", dao)
        self.assertLess(loop.index("VerifiedRangeRecovery.restore(job, recovery)"),
                        loop.index("PriorityRangeScheduler.next("))
        self.assertIn("var allowPriority = saved.isEmpty()", loop)
        self.assertIn("RangeCommitPolicy.validate(", policy)
        self.assertIn("RANGE_RECOVERY_UNPROVEN_ROW", policy)
        self.assertIn("RANGE_RECOVERY_RECEIPT_MISMATCH", policy)

    def test_sequential_resume_cannot_cascade_delete_range_receipts(self):
        src = (ROOT / "processing/ProcessingOrchestrator.kt").read_text()
        self.assertLess(src.index("if (!validResume)"), src.index("RANGE_RESUME_REQUIRED"))
        self.assertLess(src.index("RANGE_RESUME_REQUIRED"), src.index("jobDao.upsertJob("))
        self.assertIn("if (transcriptDao.getVerifiedRanges(jobId).isNotEmpty())", src)
        self.assertIn("if (rangeRecovery == null) jobDao.upsertJob(", src)
        self.assertIn("jobDao.updateRangeJob(old.copy(", src)

if __name__ == "__main__":
    unittest.main()
