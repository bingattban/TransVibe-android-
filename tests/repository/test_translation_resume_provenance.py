"""Stage 12 additive migration and conservative resume contracts."""
from pathlib import Path
import sqlite3
import re
import unittest

ROOT = Path(__file__).resolve().parents[2] / "app/src/main/java/com/transvibe/app"

class TranslationResumeProvenance(unittest.TestCase):
    def test_migration_preserves_existing_rows_with_unknown_provenance(self):
        source = (ROOT / "persistence/TransVibeDatabase.kt").read_text()
        sql = re.search(r'db.execSQL\("(ALTER TABLE `translations` ADD COLUMN `inputFingerprint` TEXT)"\)', source).group(1)
        with sqlite3.connect(":memory:") as db:
            db.execute("CREATE TABLE translations (segmentId TEXT, translatedText TEXT)")
            db.execute("INSERT INTO translations VALUES ('s1', 'original output')")
            db.execute(sql)
            self.assertEqual(db.execute("SELECT * FROM translations").fetchone(), ("s1", "original output", None))

    def test_resume_reuse_is_opt_in_and_precedes_pack_acquisition(self):
        source = (ROOT / "processing/ProcessingOrchestrator.kt").read_text()
        self.assertIn("reuseSaved: Boolean = false", source)
        self.assertIn("reuseSaved = true", source)
        self.assertIn("inputFingerprint = fingerprint", source)
        self.assertLess(source.index("TranslationReusePolicy.completed("), source.index("translationPackManager.acquirePackLease(pack)"))
        self.assertIn("TranslationReusePolicy.intermediate(", source)

    def test_incompatible_resume_refuses_before_rewriting_job(self):
        source = (ROOT / "processing/ProcessingOrchestrator.kt").read_text()
        self.assertLess(source.index("RESUME_INPUT_CHANGED"), source.index("jobDao.upsertJob("))
        self.assertIn("if (!validResume)", source)

if __name__ == "__main__":
    unittest.main()
