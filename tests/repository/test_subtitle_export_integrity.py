"""Stage 14: export formatting and error handling contracts."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[2] / "app/src/main/java/com/transvibe/app"

class SubtitleExportIntegrity(unittest.TestCase):
    def test_formatter_preserves_effective_text_and_positive_intervals(self):
        src = (ROOT / "subtitles/SubtitleFileFormatter.kt").read_text()
        for fragment in ("cue.effectiveOriginal", "cue.effectiveTranslation",
                         "cue.endUs > cue.startUs", "maxOf(cue.endUs / 1000L, startMs + 1L)",
                         "sortedWith(", "escapeVtt(text)", "Locale.US"):
            self.assertIn(fragment, src)

    def test_invalid_export_stops_before_saf_write_and_cancellation_propagates(self):
        src = (ROOT / "presentation/TransVibeViewModel.kt").read_text()
        export = src[src.index("fun exportSubtitles("):src.index("fun requestVideoBurnInCheck(")]
        self.assertLess(export.index("return@launch"), export.index("exportToSaf(uri, content)"))
        self.assertIn("Dispatchers.Default", export)
        writer = (ROOT / "subtitles/SrtVttExporter.kt").read_text()
        self.assertIn("content.toByteArray(Charsets.UTF_8)", writer)
        self.assertIn("catch (ce: CancellationException)", writer)
        self.assertIn("throw ce", writer)

if __name__ == "__main__":
    unittest.main()
