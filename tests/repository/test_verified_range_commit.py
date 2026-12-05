"""Independent range receipt migration and fail-closed transaction contracts."""
from pathlib import Path
import re
import sqlite3
import unittest

ROOT = Path(__file__).resolve().parents[2] / "app/src/main/java/com/transvibe/app"

class VerifiedRangeCommit(unittest.TestCase):
    def test_migration_keeps_legacy_jobs_and_cascades_receipts(self):
        source = (ROOT / "persistence/TransVibeDatabase.kt").read_text()
        sql = re.search(r'db.execSQL\("(CREATE TABLE IF NOT EXISTS `verified_subtitle_ranges`[^"]+)"\)', source).group(1)
        with sqlite3.connect(":memory:") as db:
            db.execute("PRAGMA foreign_keys=ON")
            db.execute("CREATE TABLE jobs(jobId TEXT PRIMARY KEY, lastCheckpointUs INTEGER)")
            db.execute("INSERT INTO jobs VALUES ('j', 8000000)")
            db.execute(sql)
            self.assertEqual(db.execute("SELECT * FROM verified_subtitle_ranges").fetchall(), [])
            db.execute("INSERT INTO verified_subtitle_ranges VALUES ('j',40000000,60000000,'ar',1)")
            self.assertEqual(db.execute("SELECT lastCheckpointUs FROM jobs").fetchone()[0], 8000000)
            db.execute("DELETE FROM jobs WHERE jobId='j'")
            self.assertEqual(db.execute("SELECT * FROM verified_subtitle_ranges").fetchall(), [])

    def test_atomic_receipt_is_not_a_sequential_checkpoint_or_playback_authority(self):
        dao = (ROOT / "persistence/Daos.kt").read_text()
        src = (ROOT / "processing/ProcessingOrchestrator.kt").read_text()
        transaction = dao[dao.index("suspend fun commitVerifiedRange("):dao.index("suspend fun promoteCompleteRangeJob(")]
        self.assertIn("@androidx.room.Transaction\n    suspend fun commitVerifiedRange", dao)
        self.assertIn("RangeCommitPolicy.validate(", transaction)
        self.assertIn("countOverlappingVerifiedRanges(", transaction)
        self.assertIn("countOverlappingRangeSegments(", transaction)
        self.assertLess(transaction.index("insertNewAsrSegments(segments)"), transaction.index("insertVerifiedRange(receipt)"))
        self.assertLess(transaction.index("upsertTranslations(translations)"), transaction.index("insertVerifiedRange(receipt)"))
        self.assertNotIn("advanceAsrCheckpoint", transaction)
        self.assertNotIn("saveLiveCoverage", transaction)
        self.assertNotIn("commitVerifiedRange(", src)

if __name__ == "__main__":
    unittest.main()
