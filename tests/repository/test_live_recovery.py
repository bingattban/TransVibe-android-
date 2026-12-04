"""Persistence and conservative restoration contracts."""
from pathlib import Path
import sqlite3
import unittest

ROOT = Path(__file__).resolve().parents[2] / "app/src/main/java/com/transvibe/app"

class LiveRecovery(unittest.TestCase):
    def test_migration_preserves_legacy_job_and_unknown_coverage(self):
        db_src = (ROOT / "persistence/TransVibeDatabase.kt").read_text()
        sql = "ALTER TABLE `jobs` ADD COLUMN `liveReadyThroughUs` INTEGER"
        self.assertIn(sql, db_src)
        self.assertIn("Migration(4, 5)", db_src)
        with sqlite3.connect(":memory:") as db:
            db.execute("CREATE TABLE jobs(jobId TEXT PRIMARY KEY, lastCheckpointUs INTEGER)")
            db.execute("INSERT INTO jobs VALUES ('old', 12000000)")
            db.execute(sql)
            self.assertEqual(db.execute("SELECT * FROM jobs").fetchone(), ("old", 12000000, None))

    def test_marker_saved_before_publication_and_only_verified_prefix_restored(self):
        src = (ROOT / "processing/ProcessingOrchestrator.kt").read_text()
        self.assertLess(src.index("if (!validResume)"), src.index("LiveRecoveryPolicy.restore("))
        self.assertLess(src.index("jobDao.saveLiveCoverage(jobId, next.readyThroughUs)"),
                        src.index("_progressivePlayback.value = next"))
        self.assertIn("liveReadyThroughUs = recoveredLive?.readyThroughUs", src)
        self.assertIn("var progressiveAvailable = existing == null", src)
        policy = (ROOT / "processing/LiveRecoveryPolicy.kt").read_text()
        self.assertIn("TranslationReusePolicy.completed", policy)
        self.assertIn("job.liveReadyThroughUs ?: return null", policy)

if __name__ == "__main__":
    unittest.main()
