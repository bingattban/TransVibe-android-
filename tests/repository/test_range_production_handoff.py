"""Activation must be exclusive, preserve receipts on recovery, and promote atomically."""
from pathlib import Path
import sqlite3
import unittest

ROOT = Path(__file__).resolve().parents[2] / "app/src/main/java/com/transvibe/app"

class RangeProductionHandoff(unittest.TestCase):
    def test_only_validated_window_barrier_can_switch_to_exclusive_range_loop(self):
        s = (ROOT / "processing/ProcessingOrchestrator.kt").read_text()
        start = s.index("val consumer = launch")
        end = s.index("val handoff = rangeHandoff")
        barrier = s[start:end]
        self.assertIn("PriorityRangeScheduler.previewPriority(", barrier)
        self.assertIn("VerifiedRangeRecovery.restore(snapshot.job, snapshot)", barrier)
        self.assertLess(barrier.index("rangeHandoff = snapshot"), barrier.index("producer.cancel()"))
        self.assertIn("producer.join()", barrier)
        self.assertIn("consumer.join()", barrier)
        self.assertIn("channel.cancel()", barrier)
        self.assertIn("releaseProgressiveSession(progressiveSession)", barrier)
        self.assertIn('check(pcmBudget.activeBytes == 0)', s[end:])
        self.assertLess(s.index("loop.run(handoff.job"), s.index("transcriptDao.finishVerifiedRangeJob("))

    def test_recovery_does_not_replace_job_and_failures_preserve_checkpoint(self):
        s = (ROOT / "processing/ProcessingOrchestrator.kt").read_text()
        self.assertIn("if (rangeRecovery == null) jobDao.upsertJob(", s)
        self.assertIn("jobDao.updateRangeJob(old.copy(", s)
        self.assertIn("handoff?.job?.lastCheckpointUs ?: inspection.durationUs", s)
        self.assertIn("releaseProgressiveSession(rangeSession)", s)

    def test_final_promotion_is_atomic_and_clears_only_promoted_receipts(self):
        d = (ROOT / "persistence/Daos.kt").read_text()
        self.assertIn("@androidx.room.Update\n    suspend fun updateRangeJob", d)
        self.assertIn("@androidx.room.Transaction\n    suspend fun finishVerifiedRangeJob", d)
        body = d[d.index("suspend fun finishVerifiedRangeJob"):d.index("suspend fun upsertSegments")]
        self.assertLess(body.index("VerifiedRangeRecovery.restore("), body.index("promoteCompleteRangeJob("))
        self.assertLess(body.index("promoteCompleteRangeJob("), body.index("removePromotedRangeReceipts("))
        with sqlite3.connect(":memory:") as db:
            db.executescript("""
              PRAGMA foreign_keys=ON;
              CREATE TABLE jobs(jobId TEXT PRIMARY KEY, durationUs INTEGER, state TEXT, lastCheckpointUs INTEGER, liveReadyThroughUs INTEGER, updatedAtMs INTEGER);
              CREATE TABLE verified_subtitle_ranges(jobId TEXT REFERENCES jobs(jobId) ON DELETE CASCADE, startUs INTEGER, endUs INTEGER);
              CREATE TABLE transcript_segments(jobId TEXT, text TEXT);
              INSERT INTO jobs VALUES ('j',100,'RECOGNIZING',10,10,0);
              INSERT INTO verified_subtitle_ranges VALUES ('j',10,100);
              INSERT INTO transcript_segments VALUES ('j','saved');
            """)
            db.execute("UPDATE jobs SET state='DECODING' WHERE jobId='j'")
            self.assertEqual(db.execute("SELECT COUNT(*) FROM verified_subtitle_ranges").fetchone()[0], 1)
            db.commit()
            try:
                with db:
                    db.execute("UPDATE jobs SET state='COMPLETED',lastCheckpointUs=durationUs,liveReadyThroughUs=durationUs WHERE jobId='j'")
                    db.execute("DELETE FROM verified_subtitle_ranges WHERE jobId='j'")
                    raise RuntimeError("simulated interruption")
            except RuntimeError:
                pass
            self.assertEqual(db.execute("SELECT lastCheckpointUs FROM jobs").fetchone()[0],10)
            self.assertEqual(db.execute("SELECT COUNT(*) FROM verified_subtitle_ranges").fetchone()[0],1)
            self.assertEqual(db.execute("SELECT text FROM transcript_segments").fetchone()[0],"saved")

if __name__ == "__main__":
    unittest.main()
