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
           "committedRangeUs", "asrInputMeasuredCalls", "asrInputAudioUs",
           "asrInputShortCalls", "asrInputMaxUs")
REQUIRED = ("audioMs", "wallMs", "asrAttempts", "samples", "pcmRemainingBytes")
OUTCOMES = ("COMPLETED", "FAILED", "CANCELLED")
# Only approved catalog IDs may appear in output; never echo arbitrary log strings.
MODEL_IDS = frozenset((
    "whisper-tiny", "whisper-base", "whisper-small", "whisper-medium",
    "whisper-large-v3-turbo", "moonshine-base-ar", "moonshine-tiny-en-int8",
    "sensevoice-small-int8",
))
PREFIX = re.compile(r"\bTransVibePerf\b(?P<metadata>.*?)\bschema=(?P<schema>\S+)")


def parse_line(line):
    match = PREFIX.search(line)
    if not match:
        return None
    if match.group("schema") != "1":
        raise ValueError("unsupported telemetry schema")
    metadata = {}
    for key, value in re.findall(r"\b(model|threads)=(\S+)", match.group("metadata")):
        if key in metadata:
            raise ValueError("duplicate cohort metadata")
        metadata[key] = value
    model = metadata.get("model")
    threads = metadata.get("threads")
    if model is not None and model not in MODEL_IDS:
        raise ValueError("unknown model ID")
    if threads is not None and not re.fullmatch(r"[1-9][0-9]{0,3}", threads):
        raise ValueError("invalid thread count")
    if (model is None) != (threads is None):
        raise ValueError("incomplete cohort metadata")
    fields = {}
    for key, value in re.findall(r"\b(\w+)=(\S+)", line[match.start("schema")-7:]):
        if key in fields:
            raise ValueError("duplicate telemetry field")
        fields[key] = value
    if fields.get("outcome") not in OUTCOMES or fields.get("retry") not in ("true", "false"):
        raise ValueError("invalid outcome or retry flag")
    row = {"outcome": fields["outcome"], "retry": fields["retry"] == "true",
           "model": model, "threads": int(threads) if threads is not None else None}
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
    # Legacy logs without metadata stay separate; never infer an identity.
    keys = sorted({(r["audioMs"], r["model"], r["threads"]) for r in eligible},
                  key=lambda key: (key[0], key[1] or "", key[2] or 0))
    cohorts = []
    for duration, model, threads in keys:
        group = [r for r in eligible
                 if (r["audioMs"], r["model"], r["threads"]) == (duration, model, threads)]
        metrics = {}
        for key in ("wallMs", "modelOpenMs", "asrCallWallMs", "asrAttempts",
                    "translationWallMs", "fullJobRtf", "firstPlayableMs",
                    "sampledPssMaxKb", "sampledThermalMax", "verifiedRangeWallMs",
                    "asrInputMeasuredCalls", "asrInputAudioUs", "asrInputShortCalls", "asrInputMaxUs"):
            values = [r[key] for r in group if r[key] is not None]
            metrics[key] = {"n": len(values), "median": round(median(values), 4) if values else None}
        cohorts.append({"audioMs": duration, "model": model, "threads": threads,
                        "attempts": len(group), "metrics": metrics})
    return {"parsed": len(rows), "rejected": rejected,
            "outcomes": {o: sum(r["outcome"] == o for r in rows) for o in OUTCOMES},
            "retried": sum(r["retry"] for r in rows),
            "missingCohortMetadata": sum(r["model"] is None for r in rows),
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
