"""Summarize redacted TransVibePerf schema=1 logs locally, one cohort at a time."""
import argparse
import json
import re
from pathlib import Path
from statistics import median

NUMERIC = ("audioMs", "wallMs", "inspectMs", "modelOpenMs", "streamWallMs",
           "asrCallWallMs", "asrAttempts", "translationWallMs", "sampledPssMaxKb",
           "sampledThermalMax", "samples", "pcmPeakBytes", "pcmRemainingBytes",
           "firstPlayableMs", "verifiedRangeWallMs", "priorityRanges", "gapRanges",
           "committedRangeUs")
REQUIRED = ("audioMs", "wallMs", "asrAttempts", "samples", "pcmRemainingBytes")
OUTCOMES = ("COMPLETED", "FAILED", "CANCELLED")
PREFIX = re.compile(r"\bTransVibePerf\b.*?\bschema=(\S+)")


def parse_line(line):
    match = PREFIX.search(line)
    if not match:
        return None
    if match.group(1) != "1":
        raise ValueError("unsupported telemetry schema")
    fields = {}
    for key, value in re.findall(r"\b(\w+)=(\S+)", line[match.start(1)-7:]):
        if key in fields:
            raise ValueError("duplicate telemetry field")
        fields[key] = value
    if fields.get("outcome") not in OUTCOMES or fields.get("retry") not in ("true", "false"):
        raise ValueError("invalid outcome or retry flag")
    row = {"outcome": fields["outcome"], "retry": fields["retry"] == "true"}
    for key in NUMERIC:
        value = fields.get(key, "NA")
        if value == "NA" and key not in REQUIRED:
            row[key] = None
        elif re.fullmatch(r"[0-9]+", value):
            row[key] = int(value)
        else:
            raise ValueError("invalid numeric telemetry field")
    # Compute RTF from the measured values; do not coerce unavailable values to zero.
    row["fullJobRtf"] = (
        row["wallMs"] / row["audioMs"]
        if row["outcome"] == "COMPLETED" and not row["retry"]
        and row["audioMs"] > 0 and row["wallMs"] > 0 else None
    )
    return row


def summarize(lines):
    rows = []
    rejected = 0
    for line in lines:
        try:
            row = parse_line(line)
        except ValueError:
            rejected += 1
            continue
        if row is not None:
            rows.append(row)
    eligible = [r for r in rows if r["fullJobRtf"] is not None]
    durations = sorted({r["audioMs"] for r in eligible})
    # Never pool different clip durations, even if a caller mixed files by mistake.
    cohorts = []
    for duration in durations:
        group = [r for r in eligible if r["audioMs"] == duration]
        metrics = {}
        for key in ("wallMs", "modelOpenMs", "asrCallWallMs", "asrAttempts",
                    "translationWallMs", "fullJobRtf", "firstPlayableMs",
                    "sampledPssMaxKb", "sampledThermalMax", "verifiedRangeWallMs"):
            values = [r[key] for r in group if r[key] is not None]
            metrics[key] = {"n": len(values), "median": round(median(values), 4) if values else None}
        cohorts.append({"audioMs": duration, "attempts": len(group), "metrics": metrics})
    return {"parsed": len(rows), "rejected": rejected,
            "outcomes": {o: sum(r["outcome"] == o for r in rows) for o in OUTCOMES},
            "retried": sum(r["retry"] for r in rows),
            "nonzeroPcmRemaining": sum(r["pcmRemainingBytes"] > 0 for r in rows),
            "freshCompletedCohorts": cohorts}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("log", type=Path, help="Local log from one model/build/settings cohort")
    args = parser.parse_args()
    with args.log.open(encoding="utf-8", errors="replace") as source:
        report = summarize(source)
    print(json.dumps(report, indent=2, allow_nan=False))
    return 0 if report["parsed"] and not report["rejected"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
