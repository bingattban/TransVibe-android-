#!/usr/bin/env python3
"""Offline field comparison; only aggregate metrics leave the text inputs."""
import argparse
import csv
import hashlib
from statistics import median
import json
import re
import sys
import unicodedata
from pathlib import Path

WHISPER = ("whisper-tiny", "whisper-base", "whisper-small", "whisper-medium",
           "whisper-large-v3-turbo")
LANGUAGES = {m: frozenset("auto ar en fr de es tr ur ja ko zh".split()) for m in WHISPER}
LANGUAGES.update({"moonshine-base-ar": {"ar"}, "moonshine-tiny-en-int8": {"en"},
                  "sensevoice-small-int8": {"zh", "yue", "en", "ja", "ko"}})
METRICS = ("audioMs", "wallMs", "firstPlayableMs", "asrCallWallMs", "asrAttempts",
           "translationWallMs", "sampledPssMaxKb", "sampledThermalMax", "threads",
           "rangeAsrMs", "rangeTranslateMs", "inspectMs", "modelOpenMs", "streamWallMs",
           "packPreflightMs", "producerWallMs", "decodeActiveMs", "resampleMs", "vadMs",
           "asrPersistMs", "finalizeMs", "cleanupMs", "samples", "pcmPeakBytes",
           "pcmRemainingBytes", "verifiedRangeWallMs", "rangeDecodeActiveMs",
           "rangeResampleMs", "rangeVadMs", "rangeCommitMs", "priorityRanges",
           "gapRanges", "committedRangeUs", "asrInputMeasuredCalls", "asrInputAudioUs",
           "asrInputShortCalls", "asrInputMaxUs")

def normalized(text):
    # Deliberately retain punctuation, diacritics and numbers; no Arabic stemming.
    return " ".join(unicodedata.normalize("NFC", text.casefold()).split())

def distance(left, right):
    # Unit-cost Levenshtein, two rows. Reject unexpectedly large workloads.
    if len(left) * len(right) > 10_000_000:
        raise ValueError("Reference comparison too large; use shorter clips")
    if len(right) > len(left):
        left, right = right, left
    row = list(range(len(right) + 1))
    for i, a in enumerate(left, 1):
        next_row = [i]
        for j, b in enumerate(right, 1):
            next_row.append(min(row[j] + 1, next_row[-1] + 1,
                                row[j - 1] + (a != b)))
        row = next_row
    return row[-1]

def scores(reference, observed):
    ref, hyp = normalized(reference), normalized(observed)
    words = ref.split()
    chars = ref.replace(" ", "")
    if not words or not chars:
        raise ValueError("Reference must contain nonblank text")
    wd = distance(words, hyp.split())
    cd = distance(chars, hyp.replace(" ", ""))
    return {"wordEdits": wd, "referenceWords": len(words),
            "wer": round(wd / len(words), 6), "charEdits": cd,
            "referenceChars": len(chars), "cer": round(cd / len(chars), 6)}

def single_attempt(log, model, source, expected_ms):
    if ("WARNING: Some local diagnostic writes failed." in log or
            "WARNING: Older diagnostic events were discarded by retention." in log):
        raise ValueError("Diagnostic history incomplete; collect another log")
    events = {"PROCESS_START": [], "PROCESS_END": []}
    for line in log.splitlines():
        parts = line.split()
        if len(parts) < 2 or parts[1] not in events:
            continue
        if not parts[0].isdigit():
            raise ValueError("Invalid diagnostic timestamp")
        fields = {}
        for pair in parts[2:]:
            key, sep, value = pair.partition("=")
            if not sep or key in fields:
                raise ValueError("Invalid diagnostic fields")
            fields[key] = value
        events[parts[1]].append((int(parts[0]), fields))
    if any(len(items) != 1 for items in events.values()):
        raise ValueError("Use one fresh attempt per exported log")
    started, start = events["PROCESS_START"][0]
    ended, end = events["PROCESS_END"][0]
    job = start.get("job", "")
    if not re.fullmatch("[0-9a-fA-F]{8}", job) or job != end.get("job") or ended < started:
        raise ValueError("Unmatched attempt")
    if start.get("model") != model or end.get("model") != model:
        raise ValueError("Model mismatch")
    if start.get("source") != source or start.get("target") != "ar":
        raise ValueError("Language mismatch")
    if end.get("schema") != "1" or end.get("retry") != "false":
        raise ValueError("Unsupported schema or resumed attempt")
    outcome = end.get("outcome")
    if outcome not in ("COMPLETED", "FAILED", "CANCELLED"):
        raise ValueError("Unknown outcome")
    result = {"outcome": outcome, "jobToken": job}
    for field in METRICS:
        value = end.get(field, "NA")
        if value == "NA":
            result[field] = None
        elif re.fullmatch("[0-9]+", value):
            result[field] = int(value)
        else:
            raise ValueError("Invalid numeric metric")
    if outcome == "COMPLETED":
        if result["audioMs"] != expected_ms or not result["wallMs"]:
            raise ValueError("Duration mismatch or missing wall time")
        result["rtf"] = round(result["wallMs"] / expected_ms, 6)
    else:
        result["rtf"] = None
    return result

def read_text(root, path, max_bytes=512 * 1024):
    file = root / path
    if file.stat().st_size > max_bytes:
        raise ValueError("Input exceeds allowed size; use shorter clips")
    return file.read_text(encoding="utf-8-sig")

def evidence_texts(data, row):
    expected = {"schema": 1, "jobToken": row["jobToken"], "model": row["model"],
                "source": row["source"], "target": "ar", "audioMs": row["audioMs"],
                "textKind": "saved_machine_cues"}
    if not isinstance(data, dict) or any(data.get(k) != v for k, v in expected.items()):
        raise ValueError("Evidence does not match the completed attempt")
    cues = data["cues"]
    if not isinstance(cues, list) or len(cues) > 10000:
        raise ValueError("Invalid evidence cues")
    originals, translations = [], []
    previous = (-1, -1)
    for cue in cues:
        start, end = cue["startUs"], cue["endUs"]
        if (type(start) is not int or type(end) is not int or
                not 0 <= start < end < (row["audioMs"] + 1) * 1000 or
                (start, end) < previous):
            raise ValueError("Invalid evidence timestamps")
        previous = (start, end)
        original, arabic = cue["original"], cue["arabic"]
        if not isinstance(original, str) or (arabic is not None and not isinstance(arabic, str)):
            raise ValueError("Invalid evidence text")
        originals.append(original)
        translations.append(arabic or "")
    return {"transcript": " ".join(originals), "arabic": " ".join(translations)}

def evaluate(manifest, root):
    if manifest.get("schema") != 1:
        raise ValueError("Unsupported manifest schema")
    clips = manifest["clips"]
    rows = []
    used = set()
    used_digests = set()
    for run in manifest["runs"]:
        model, source = run["model"], run["source"]
        clip_id = run["clip"]
        clip = clips[clip_id]
        if model not in LANGUAGES or source not in LANGUAGES[model]:
            raise ValueError("Unsupported model/source combination")
        if clip["language"] not in LANGUAGES[model] or source not in ("auto", clip["language"]):
            raise ValueError("Clip language incompatible with model/source")
        duration = clip["audioMs"]
        if type(duration) is not int or duration <= 0:
            raise ValueError("Invalid reference duration")
        log = (root / run["log"]).resolve()
        if log in used:
            raise ValueError("Duplicate attempt log")
        used.add(log)
        log_text = read_text(root, run["log"], 2 * 1024 * 1024 + 8192)
        digest = hashlib.sha256(log_text.encode("utf-8")).digest()
        if digest in used_digests:
            raise ValueError("Duplicate attempt log contents")
        used_digests.add(digest)
        cohort = run.get("cohort")
        if cohort is not None and (not isinstance(cohort, str) or
                                   not re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9_.-]{0,63}", cohort)):
            raise ValueError("Invalid cohort label")
        row = {"clip": clip_id, "model": model, "source": source, "cohort": cohort}
        row.update(single_attempt(log_text, model, source, duration))
        if row["outcome"] == "COMPLETED":
            observed = (evidence_texts(json.loads(read_text(root, run["evidence"])), row)
                        if "evidence" in run else None)
            for prefix, ref_key, output_key in (
                ("asr", "referenceTranscript", "transcript"),
                ("ar", "referenceArabic", "arabic"),
            ):
                text = observed[output_key] if observed is not None else read_text(root, run[output_key])
                metrics = scores(read_text(root, clip[ref_key]), text)
                row.update({prefix + "_" + key: value for key, value in metrics.items()})
        rows.append(row)
    if not rows:
        raise ValueError("No attempts")
    return rows

def summarize(rows):
    """Group only explicitly comparable attempts. Missing data stays missing."""
    groups = {}
    for row in rows:
        if not row.get("cohort"):
            raise ValueError("Summary requires an explicit cohort for every attempt")
        key = (row["cohort"], row["clip"], row["source"], row["model"])
        groups.setdefault(key, []).append(row)
    result = []
    for (cohort, clip, source, model), attempts in sorted(groups.items()):
        completed = [r for r in attempts if r["outcome"] == "COMPLETED"]
        group = {"cohort": cohort, "clip": clip, "source": source, "model": model,
                 "attempts": len(attempts), "completed": len(completed),
                 "failed": sum(r["outcome"] == "FAILED" for r in attempts),
                 "cancelled": sum(r["outcome"] == "CANCELLED" for r in attempts),
                 "completionRate": round(len(completed) / len(attempts), 6),
                 "repetitionStatus": "THREE_OR_MORE_COMPLETED" if len(completed) >= 3
                                     else "INSUFFICIENT_COMPLETED"}
        # Weighted lexical error rates from edit counts, not means of percentages.
        for prefix in ("asr", "ar"):
            for ratio, edits, total in (("wer", "wordEdits", "referenceWords"),
                                        ("cer", "charEdits", "referenceChars")):
                numerator = sum(r[prefix + "_" + edits] for r in completed)
                denominator = sum(r[prefix + "_" + total] for r in completed)
                group[prefix + "_" + edits] = numerator
                group[prefix + "_" + total] = denominator
                group[prefix + "_" + ratio] = round(numerator / denominator, 6) if denominator else None
        # Only completed attempts contribute to speed/resource comparison.
        # Report sample counts beside medians and maxima, including missing measurements.
        for field in METRICS + ("rtf",):
            values = [r[field] for r in completed if r.get(field) is not None]
            group[field + "_n"] = len(values)
            group[field + "_median"] = median(values) if values else None
            group[field + "_max"] = max(values) if values else None
        result.append(group)
    return result

def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("manifest", type=Path)
    parser.add_argument("--summary", action="store_true", help="Group repeated runs by explicit cohort, clip, source and model")
    args = parser.parse_args(argv)
    try:
        data = json.loads(read_text(args.manifest.parent, args.manifest.name))
        rows = evaluate(data, args.manifest.parent)
        if args.summary:
            rows = summarize(rows)
    except (OSError, ValueError, KeyError, TypeError) as error:
        # Do not echo input text, private paths or JSON field values.
        print("Benchmark input invalid: check manifest, references and complete fresh logs.",
              file=sys.stderr)
        return 2
    fields = list(dict.fromkeys(key for row in rows for key in row))
    writer = csv.DictWriter(sys.stdout, fieldnames=fields, lineterminator="\n")
    writer.writeheader()
    writer.writerows(rows)
    return 0

if __name__ == "__main__":
    sys.exit(main())
