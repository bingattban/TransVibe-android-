"""Test bounded live SQL with actual SQLite and preserved full-result path."""
from pathlib import Path
import re
import sqlite3
import unittest

ROOT = Path(__file__).resolve().parents[2] / "app/src/main/java/com/transvibe/app"

class LiveSubtitlePages(unittest.TestCase):
    def test_query_is_job_scoped_bounded_and_excludes_unpublished_rows(self):
        source = (ROOT / "persistence/Daos.kt").read_text()
        sql = re.search(r'@Query\("""\s*(SELECT s\.\*.*?LIMIT :maxRows)\s*"""\)', source, re.S).group(1)
        with sqlite3.connect(":memory:") as db:
            db.executescript("""
                CREATE TABLE transcript_segments(segmentId TEXT, jobId TEXT, sourceIndex INTEGER,
                    segmentOrder INTEGER, startUs INTEGER, endUs INTEGER);
                CREATE TABLE translations(segmentId TEXT, jobId TEXT, targetLanguage TEXT, translatedText TEXT);
                INSERT INTO transcript_segments VALUES
                    ('a','job',0,0,0,5),('b','job',1,0,10,20),
                    ('c','job',2,0,20,35),('d','other',0,0,10,20);
                INSERT INTO translations VALUES ('b','job','ar','correct'),('b','other','ar','wrong'),
                    ('b','job','en','english');
            """)
            args = dict(jobId="job", targetLang="ar", readStartUs=6, readEndUs=25, maxRows=2)
            rows = db.execute(sql, args).fetchall()
            self.assertEqual(rows, [('b','job',1,0,10,20,'correct')])
            args.update(readStartUs=0, maxRows=1)
            self.assertEqual(len(db.execute(sql, args).fetchall()), 1)

    def test_live_player_reads_page_and_final_export_keeps_full_results(self):
        player = (ROOT / "presentation/screens/PlayerPreviewScreen.kt").read_text()
        orchestrator = (ROOT / "processing/ProcessingOrchestrator.kt").read_text()
        self.assertIn("requestedRange, matchingLive?.complete", player)
        self.assertIn("ProgressiveSeekPolicy.canUsePage(matchingLive, loadedCoverage, loadedRange, requested)", player)
        self.assertIn("matchingLive, loadedCoverage, loadedRange, player.currentPosition", player)
        self.assertIn("findLiveCue(currentCues", player)
        self.assertIn("LIVE_SUBTITLE_PAGE_LIMIT", orchestrator)
        self.assertIn("LIVE_SUBTITLE_PAGE_INCOMPLETE", orchestrator)
        self.assertIn("suspend fun loadCuesForJob", orchestrator)
        self.assertIn("transcriptDao.getSegmentsForJob(jobId)", orchestrator)

if __name__ == "__main__":
    unittest.main()
