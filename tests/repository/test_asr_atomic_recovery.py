"""Recovery identity and transaction contract; SQLite validates rollback semantics."""
from pathlib import Path
import sqlite3
import unittest

ROOT = Path(__file__).resolve().parents[2] / "app/src/main/java/com/transvibe/app"

class AsrAtomicRecovery(unittest.TestCase):
    def test_production_commits_before_translation_and_allocates_from_saved_index(self):
        dao = (ROOT / "persistence/Daos.kt").read_text()
        source = (ROOT / "processing/ProcessingOrchestrator.kt").read_text()
        self.assertIn("SELECT MAX(sourceIndex) FROM transcript_segments WHERE jobId = :jobId", dao)
        self.assertIn("@Insert(onConflict = OnConflictStrategy.ABORT)", dao)
        self.assertIn("@androidx.room.Transaction\n    suspend fun commitAsrSegment", dao)
        self.assertIn("segments.all { it.jobId == jobId }", dao)
        self.assertLess(dao.index("if (segments.isNotEmpty()) insertNewAsrSegments(segments)"),
                        dao.index("check(advanceAsrCheckpoint("))
        self.assertIn("== 1", dao[dao.index("check(advanceAsrCheckpoint("):])
        self.assertIn("nextSourceIndex(transcriptDao.maxSavedSourceIndex(jobId))", source)
        self.assertIn("var chunkIdx = firstSourceIndex", source)
        self.assertNotIn("var chunkIdx = (resumeFromUs", source)
        self.assertLess(source.index("transcriptDao.commitAsrSegment("), source.index("batch = entities"))

    def test_sqlite_collision_rolls_back_and_max_is_job_scoped(self):
        with sqlite3.connect(":memory:") as db:
            db.executescript("""
                CREATE TABLE jobs(jobId TEXT PRIMARY KEY, lastCheckpointUs INTEGER);
                CREATE TABLE segments(jobId TEXT, sourceIndex INTEGER, segmentOrder INTEGER,
                    originalText TEXT, UNIQUE(jobId,sourceIndex,segmentOrder));
                INSERT INTO jobs VALUES ('a', 100);
                INSERT INTO segments VALUES ('a', 5, 0, 'saved'), ('b', 99, 0, 'other');
            """)
            self.assertEqual(db.execute("SELECT MAX(sourceIndex) FROM segments WHERE jobId='a'").fetchone()[0], 5)
            with self.assertRaises(sqlite3.IntegrityError):
                with db:
                    db.execute("INSERT INTO segments VALUES ('a', 6, 0, 'new')")
                    db.execute("INSERT INTO segments VALUES ('a', 5, 0, 'collision')")
                    db.execute("UPDATE jobs SET lastCheckpointUs=200 WHERE jobId='a'")
            self.assertEqual(db.execute("SELECT lastCheckpointUs FROM jobs WHERE jobId='a'").fetchone()[0], 100)
            self.assertEqual(db.execute("SELECT originalText FROM segments WHERE jobId='a'").fetchall(), [('saved',)])
            with db:
                db.execute("INSERT INTO segments VALUES ('a', 6, 0, 'new')")
                db.execute("UPDATE jobs SET lastCheckpointUs=200 WHERE jobId='a'")
            self.assertEqual(db.execute("SELECT lastCheckpointUs FROM jobs WHERE jobId='a'").fetchone()[0], 200)

if __name__ == "__main__":
    unittest.main()
