"""Final reference feedback without premature success or unsafe selection."""
from pathlib import Path
import unittest

UI = Path(__file__).resolve().parents[2] / "app/src/main/java/com/transvibe/app/presentation/screens"

class FinalReferenceHistorySettings(unittest.TestCase):
    def test_history_feedback_requires_observed_deletion(self):
        history = (UI / "HistoryScreen.kt").read_text(encoding="utf-8")
        for token in ("LaunchedEffect(jobs, awaitingDeletion, isArabic)",
                      "ids.isNotEmpty() && jobs.none { it.jobId in ids }",
                      "awaitingDeletion = emptySet()", "LocalAppSnackbar.current",
                      "ids.intersect(jobs.map { it.jobId }.toSet())",
                      "filtered.mapTo(linkedSetOf()) { it.jobId }",
                      "searchQuery = it; selected = emptySet()"):
            self.assertIn(token, history)
        self.assertEqual(history.count("showSnackbar("), 1)
        self.assertLess(history.index("jobs.none { it.jobId in ids }"), history.index("showSnackbar("))

    def test_settings_reports_cleanup_request_not_unverified_success(self):
        settings = (UI / "SettingsScreen.kt").read_text(encoding="utf-8")
        self.assertIn("LocalAppSnackbar.current", settings)
        self.assertIn("Temp cache cleanup requested", settings)
        self.assertLess(settings.index("viewModel.clearAppCache(app)"),
                        settings.index("Temp cache cleanup requested"))
        self.assertNotIn("Temp cache cleared", settings)

if __name__ == "__main__":
    unittest.main()
