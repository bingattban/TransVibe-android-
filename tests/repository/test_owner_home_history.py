"""Staged owner Home/History UI, preserving established processing routes."""
from pathlib import Path
import unittest

UI = Path(__file__).resolve().parents[2] / "app/src/main/java/com/transvibe/app/presentation/screens"

class OwnerHomeHistory(unittest.TestCase):
    def test_home_uses_catalog_total_and_real_thumbnails(self):
        s = (UI / "HomeScreen.kt").read_text(encoding="utf-8")
        for token in ("ModelCatalog.ALL.size", "VideoThumbnailBox(", "mediaUriString = job.mediaUriString",
                      "onNewVideo(uri.toString())", "onProceedSetup = onSetup", "ActivityResultContracts.OpenDocument()",
                      "BuildConfig.DIAGNOSTIC_NATIVE_BUILD_SKIPPED", "onOpenJob(job.jobId)"):
            self.assertIn(token, s)
        self.assertNotIn("$readyCount/7", s)
        # Reference moves the debug/preview benchmark to Settings, not Home.
        self.assertNotIn("BuildConfig.ENABLE_BENCHMARK_PANEL", s)
        settings = (UI / "SettingsScreen.kt").read_text(encoding="utf-8")
        self.assertIn("BuildConfig.ENABLE_BENCHMARK_PANEL", settings)
        self.assertIn("onClick = onBenchmark", settings)

    def test_search_combines_status_and_name_or_model(self):
        s = (UI / "HistoryScreen.kt").read_text(encoding="utf-8")
        for token in ("remember(jobs, filter, searchQuery)", "val q = searchQuery.trim()",
                      "if (q.isBlank()) byStatus", "else byStatus.filter",
                      "it.mediaTitle.contains(q, ignoreCase = true)", "it.actualModelId.contains(q, ignoreCase = true)",
                      "VideoThumbnailBox(", ".clickable(onClick = onOpen)", "resumeJobId = job.jobId"):
            self.assertIn(token, s)

    def test_delete_selection_never_includes_hidden_search_results(self):
        s = (UI / "HistoryScreen.kt").read_text(encoding="utf-8")
        for token in ("filtered.all { it.jobId in selected }", "filtered.mapTo(linkedSetOf()) { it.jobId }",
                      "searchQuery = it; selected = emptySet()", "filter = it.toIntOrNull() ?: 0; selected = emptySet()",
                      "pendingDelete = selected", "ids.forEach { viewModel.deleteJob(it) }"):
            self.assertIn(token, s)
        self.assertNotIn("else jobs.mapTo", s)
        # Success notification is now allowed only after the observed list confirms deletion.
        self.assertEqual(s.count("showSnackbar("), 1)
        self.assertLess(s.index("jobs.none { it.jobId in ids }"), s.index("showSnackbar("))
        self.assertLess(s.index("showSnackbar("), s.index("ids.forEach { viewModel.deleteJob(it) }"))

if __name__ == "__main__":
    unittest.main()
