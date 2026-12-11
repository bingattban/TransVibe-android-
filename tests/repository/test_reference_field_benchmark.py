"""Reference comparator tests with synthetic text/telemetry, not model accuracy."""
import runpy
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
M = runpy.run_path(str(ROOT / "scripts/reference_field_benchmark.py"))
scores = M["scores"]
attempt = M["single_attempt"]
evaluate = M["evaluate"]

def fixture(model="whisper-base", source="en", outcome="COMPLETED", retry="false"):
    return (
        f"1000 PROCESS_START job=1234abcd model={model} source={source} target=ar\n"
        f"3000 PROCESS_END job=1234abcd model={model} schema=1 outcome={outcome} "
        f"retry={retry} audioMs=1000 wallMs=2000 firstPlayableMs=NA "
        "sampledPssMaxKb=512000 threads=4 asrAttempts=2\n"
    )

class ReferenceFieldBenchmarkTest(unittest.TestCase):
    def test_eight_models_match_catalog(self):
        catalog = (ROOT / "app/src/main/java/com/transvibe/app/models/ModelCatalog.kt").read_text()
        self.assertEqual(8, len(M["LANGUAGES"]))
        for model in M["LANGUAGES"]:
            self.assertIn(f'"{model}"', catalog)
        self.assertEqual({"ar"}, M["LANGUAGES"]["moonshine-base-ar"])
        self.assertEqual({"en"}, M["LANGUAGES"]["moonshine-tiny-en-int8"])

    def test_exact_reference_and_unicode_normalization(self):
        self.assertEqual(0, scores("HELLO  world", "hello\nworld")["wer"])
        self.assertEqual(0, scores("أهلاً", "ا\u0654هلاً")["cer"])
        self.assertEqual(1, scores("123", "124")["wordEdits"])
        self.assertGreater(scores("مرحبا", "مرحباً")["cer"], 0)

    def test_errors_and_insertions_not_clipped(self):
        self.assertEqual(0.5, scores("one two", "one")["wer"])
        self.assertEqual(2.0, scores("one", "one two three")["wer"])
        self.assertEqual(1.0, scores("one two", "")["cer"])
        with self.assertRaises(ValueError):
            scores(" ", "word")

    def test_matching_attempt_and_missing_metrics(self):
        row = attempt(fixture(), "whisper-base", "en", 1000)
        self.assertEqual("COMPLETED", row["outcome"])
        self.assertEqual(2.0, row["rtf"])
        self.assertEqual(512000, row["sampledPssMaxKb"])
        self.assertIsNone(row["firstPlayableMs"])
        self.assertIsNone(row["rangeAsrMs"])

    def test_incompatible_or_ambiguous_logs_rejected(self):
        for log in (fixture() * 2, fixture(retry="true"),
                    fixture().replace("audioMs=1000", "audioMs=900"),
                    fixture().replace("3000 PROCESS_END job=1234abcd", "3000 PROCESS_END job=1234abce"),
                    fixture(model="whisper-small"), fixture(source="auto"),
                    fixture() + "WARNING: Some local diagnostic writes failed.\n",
                    fixture() + "WARNING: Older diagnostic events were discarded by retention.\n"):
            with self.subTest(log=log), self.assertRaises(ValueError):
                attempt(log, "whisper-base", "en", 1000)

    def test_failed_attempt_never_has_rtf(self):
        for state in ("FAILED", "CANCELLED"):
            self.assertIsNone(attempt(fixture(outcome=state), "whisper-base", "en", 1000)["rtf"])

    def test_app_evidence_matches_job_and_preserves_missing_text(self):
        row = {"jobToken": "1234abcd", "model": "whisper-base", "source": "en", "audioMs": 1000}
        evidence = {"schema": 1, "jobToken": "1234abcd", "model": "whisper-base",
                    "source": "en", "target": "ar", "audioMs": 1000,
                    "textKind": "saved_machine_cues",
                    "cues": [{"startUs": 0, "endUs": 500000, "original": "hello", "arabic": "مرحبا"},
                             {"startUs": 500000, "endUs": 1000000, "original": "world", "arabic": None}]}
        parsed = M["evidence_texts"](evidence, row)
        self.assertEqual("hello world", parsed["transcript"])
        self.assertEqual("مرحبا", parsed["arabic"].strip())
        for key, value in (("jobToken", "1234abce"), ("model", "whisper-small"),
                           ("audioMs", 999), ("textKind", "edited")):
            with self.subTest(key=key), self.assertRaises(ValueError):
                M["evidence_texts"](dict(evidence, **{key: value}), row)
        with self.assertRaises(ValueError):
            M["evidence_texts"](dict(evidence, cues=list(reversed(evidence["cues"]))), row)

    def test_manifest_separates_reference_transcript_and_translation(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            for name, content in {"ref.txt": "hello world", "ar.txt": "مرحبا بالعالم",
                                  "out.txt": "hello", "translated.txt": "مرحبا بالعالم",
                                  "run.txt": fixture(), "failed.txt": fixture(outcome="FAILED")}.items():
                (root / name).write_text(content, encoding="utf-8")
            run = {"clip": "english-1", "model": "whisper-base", "source": "en",
                   "log": "run.txt", "transcript": "out.txt", "arabic": "translated.txt"}
            manifest = {"schema": 1, "clips": {"english-1": {"language": "en", "audioMs": 1000,
                        "referenceTranscript": "ref.txt", "referenceArabic": "ar.txt"}},
                        "runs": [run, {"clip": "english-1", "model": "whisper-base",
                                      "source": "en", "log": "failed.txt"}]}
            rows = evaluate(manifest, root)
            self.assertEqual(0.5, rows[0]["asr_wer"])
            self.assertEqual(0, rows[0]["ar_cer"])
            self.assertNotIn("asr_wer", rows[1])
            self.assertEqual("FAILED", rows[1]["outcome"])
            manifest["runs"] = [run, run.copy()]
            with self.assertRaises(ValueError):
                evaluate(manifest, root)
            manifest["runs"] = [dict(run, model="moonshine-base-ar")]
            with self.assertRaises(ValueError):
                evaluate(manifest, root)

    def test_summary_separates_cohorts_models_clips_and_source_modes(self):
        base = {"cohort": "phone-cold", "clip": "english-1",
                "source": "en", "model": "whisper-base", "outcome": "FAILED"}
        rows = [base, dict(base, cohort="phone-warm"), dict(base, source="auto"),
                dict(base, model="whisper-small"), dict(base, clip="english-2")]
        result = M["summarize"](rows)
        self.assertEqual(5, len(result))
        self.assertTrue(all(r["attempts"] == 1 and r["failed"] == 1 for r in result))
        self.assertTrue(all(r["wallMs_median"] is None and r["asr_wer"] is None for r in result))
        self.assertTrue(all(r["repetitionStatus"] == "INSUFFICIENT_COMPLETED" for r in result))

    def test_summary_keeps_failure_counts_and_missing_metrics(self):
        base = {"cohort": "phone-cold", "clip": "english-1",
                "source": "en", "model": "whisper-base"}
        success = dict(base, outcome="COMPLETED", wallMs=1000, rtf=1.0,
                       sampledPssMaxKb=100, firstPlayableMs=None)
        for prefix in ("asr", "ar"):
            success.update({prefix + "_" + k: v for k, v in
                            scores("one two", "one").items()})
        second = dict(success, wallMs=3000, rtf=3.0, sampledPssMaxKb=200,
                      firstPlayableMs=500, asr_wordEdits=3, asr_referenceWords=4)
        third = dict(success, wallMs=2000, rtf=2.0, sampledPssMaxKb=None,
                     firstPlayableMs=700, asr_wordEdits=0, asr_referenceWords=2)
        row = M["summarize"]([success, second, third, dict(base, outcome="FAILED", wallMs=1),
                              dict(base, outcome="CANCELLED", wallMs=1)])[0]
        self.assertEqual((5, 3, 1, 1), tuple(row[k] for k in
                         ("attempts", "completed", "failed", "cancelled")))
        self.assertEqual(0.6, row["completionRate"])
        self.assertEqual(2000, row["wallMs_median"])
        self.assertEqual(3000, row["wallMs_max"])
        self.assertEqual(2, row["sampledPssMaxKb_n"])
        self.assertEqual(200, row["sampledPssMaxKb_max"])
        self.assertEqual(600, row["firstPlayableMs_median"])
        self.assertEqual(0.5, row["asr_wer"])
        self.assertEqual("THREE_OR_MORE_COMPLETED", row["repetitionStatus"])
        self.assertEqual(0, row["rangeAsrMs_n"])
        self.assertIsNone(row["rangeAsrMs_median"])

    def test_summary_requires_explicit_conditions(self):
        with self.assertRaises(ValueError):
            M["summarize"]([{"cohort": None}])

    def test_copied_log_cannot_inflate_repetition_count(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            for name in ("a.txt", "copy.txt"):
                (root / name).write_text(fixture(outcome="FAILED"), encoding="utf-8")
            run = {"clip": "english-1", "model": "whisper-base", "source": "en",
                   "cohort": "phone-cold", "log": "a.txt"}
            manifest = {"schema": 1, "clips": {"english-1": {"language": "en", "audioMs": 1000}},
                        "runs": [run, dict(run, log="copy.txt")]}
            with self.assertRaisesRegex(ValueError, "Duplicate attempt log contents"):
                evaluate(manifest, root)

    def test_all_numeric_processing_end_fields_are_represented(self):
        import re
        source = (ROOT / "app/src/main/java/com/transvibe/app/diagnostics/ProcessingPerformance.kt").read_text()
        fields = set(re.findall(r"\b([A-Za-z][A-Za-z0-9]*)=", source[source.index("fun summary("):]))
        fields -= {"schema", "outcome", "retry", "fullJobRtf"}
        self.assertTrue(fields)
        self.assertEqual(set(), fields - set(M["METRICS"]))


if __name__ == "__main__":
    unittest.main()
