import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[2] / "tools"))
from summarize_device_perf import parse_line, summarize


def log(wall=1000, duration=2000, outcome="COMPLETED", retry="false",
        pss="NA", remaining=0, schema=1):
    return (f"12-05 20:00:00.000  100  100 I TransVibePerf: schema={schema} "
            f"outcome={outcome} retry={retry} audioMs={duration} wallMs={wall} "
            f"asrAttempts=3 samples=2 pcmRemainingBytes={remaining} "
            f"sampledPssMaxKb={pss} asrCallWallMs=900 fullJobRtf=NA")


class DevicePerfSummaryTest(unittest.TestCase):
    def test_fresh_completed_median_excludes_retries_failures_and_cancellation(self):
        report = summarize([log(1000), log(2000), log(3000),
                            log(99999, retry="true"), log(outcome="FAILED"),
                            log(outcome="CANCELLED")])
        self.assertEqual(report["outcomes"], {"COMPLETED": 4, "FAILED": 1, "CANCELLED": 1})
        self.assertEqual(report["retried"], 1)
        cohort = report["freshCompletedCohorts"][0]
        self.assertEqual(cohort["attempts"], 3)
        self.assertEqual(cohort["metrics"]["wallMs"], {"n": 3, "median": 2000})
        self.assertEqual(cohort["metrics"]["fullJobRtf"]["median"], 1.0)

    def test_durations_are_not_pooled_and_missing_metrics_not_zero(self):
        report = summarize([log(pss="10000"), log(), log(duration=3000)])
        self.assertEqual(len(report["freshCompletedCohorts"]), 2)
        first, second = report["freshCompletedCohorts"]
        self.assertEqual(first["metrics"]["sampledPssMaxKb"], {"n": 1, "median": 10000})
        self.assertEqual(second["metrics"]["sampledPssMaxKb"], {"n": 0, "median": None})

    def test_invalid_schema_and_numbers_counted_without_echoing_private_data(self):
        report = summarize([log(schema=2), log(wall=-1), log() + " wallMs=9",
                            "other log: /private/path secret text", log(remaining=32)])
        self.assertEqual(report["rejected"], 3)
        self.assertEqual(report["parsed"], 1)
        self.assertEqual(report["nonzeroPcmRemaining"], 1)
        self.assertNotIn("private", str(report))

    def test_zero_duration_and_failed_attempt_have_no_rtf(self):
        self.assertIsNone(parse_line(log(duration=0))["fullJobRtf"])
        self.assertIsNone(parse_line(log(outcome="FAILED"))["fullJobRtf"])
        self.assertEqual(summarize([log(duration=0)])["freshCompletedCohorts"], [])

    def test_empty_input_not_treated_as_successful_run(self):
        self.assertEqual(summarize(["unrelated"])["parsed"], 0)
        self.assertEqual(summarize([])["freshCompletedCohorts"], [])


if __name__ == "__main__":
    unittest.main()
