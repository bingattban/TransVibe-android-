# Reference field benchmark (eight ASR models)

This is an offline desktop comparison helper, separate from the existing on-device Tiny thread benchmark. It never starts inference, downloads models, modifies projects, or approves a model. It reads reference texts, exported runtime diagnostics and optionally app-exported saved machine cues. The resulting CSV contains aggregate counts and measurements, not transcript contents. Use Python 3; no third-party packages.

## Collect comparable evidence

Use a short, known English speech clip and a separate known Arabic speech clip. Include names, repeated numbers and different sentence lengths. Use the same physical phone, app build, audio track, source setting, translation packs, VAD installation, power/thermal conditions and exact clip for every comparison within a language. Keep the clip identity and exact duration in milliseconds in the manifest; record device, build, model file hashes and test conditions separately in local notes. Verify these identities manually; the redacted logs do not prove all these properties. Repeat each eligible combination at least three times, alternating model order; record every failure and cancellation. Avoid comparing a cold run with a warm run without labeling the conditions. Do not edit the generated subtitles before collecting them.

| Model ID | English | Arabic |
|---|---|---|
| whisper-tiny | yes | yes |
| whisper-base | yes | yes |
| whisper-small | yes | yes |
| whisper-medium | yes | yes |
| whisper-large-v3-turbo | yes | yes |
| moonshine-base-ar | no | yes |
| moonshine-tiny-en-int8 | yes | no |
| sensevoice-small-int8 | yes | no |

Use explicit matching source languages first. Test Whisper automatic detection separately; don't force an unsupported language or substitute another model. Arabic-to-Arabic is transcript preservation, not an independent translation engine test.

For each run:
1. In Settings > Storage & Diagnostics, clear the local runtime log explicitly. Start one new job, not a resumed job. Do not run other jobs before exporting its log.
2. Export the entire runtime log. Record the actual clip duration in milliseconds (audioMs in a completed PROCESS_END; confirm against the selected clip).
3. For completed jobs, copy the original cue text and Arabic text in chronological order into separate UTF-8 plain text files (no timestamps, numbering, or duplicated bilingual export lines). Preserve all words, numbers and punctuation, without corrections. If the result is genuinely empty, retain an empty text file. An uncollected file is not an empty result.
4. For failed or cancelled jobs with a matched PROCESS_START/PROCESS_END, retain the log; no text score or real-time factor is calculated. Record incomplete/missing logs separately and recollect; never silently discard failures. Do not treat a cue warning as a correctness label.

Create benchmark.json in a local folder containing the input files. Example (the duration is illustrative, replace it with the actual value):

```json
{
  "schema": 1,
  "clips": {
    "english-1": {
      "language": "en",
      "audioMs": 41537,
      "referenceTranscript": "english-reference.txt",
      "referenceArabic": "english-arabic-reference.txt"
    },
    "arabic-1": {
      "language": "ar",
      "audioMs": 30000,
      "referenceTranscript": "arabic-reference.txt",
      "referenceArabic": "arabic-reference.txt"
    }
  },
  "runs": [
    {
      "clip": "english-1",
      "model": "whisper-base",
      "source": "en",
      "log": "base-en-1-log.txt",
      "transcript": "base-en-1-original.txt",
      "arabic": "base-en-1-translated.txt"
    },
    {
      "clip": "arabic-1",
      "model": "moonshine-base-ar",
      "source": "ar",
      "log": "moonshine-ar-1-log.txt",
      "transcript": "moonshine-ar-1-original.txt",
      "arabic": "moonshine-ar-1-translated.txt"
    }
  ]
}
```

Add one run entry for every collected attempt. The failed/cancelled form only needs clip, model, source and log. Run from the repository root:

```sh
python3 scripts/reference_field_benchmark.py /path/to/benchmark.json > results.csv
```

An invalid or missing input exits 2 instead of emitting a misleading partial report. All logs must contain exactly one matching fresh attempt; schema 1, matching model, job token, source and Arabic target are required. Each log path can be used only once. Completed runs must match the declared duration exactly. This is not proof of media identity; the operator must verify identical clips.

## Interpret the results

- asr_wer/asr_cer: Levenshtein word/character error ratios against the spoken reference; smaller is better. NFC, casefold and whitespace normalization only. Punctuation, diacritics, digits are retained; CER excludes whitespace. Words are whitespace-delimited (not a morphological metric). Insertions may make ratios greater than 1. Multiply ratios by 100 for percentages.
- ar_wer/ar_cer: lexical distance to one Arabic reference, not semantic accuracy. A good alternative translation may differ substantially. Review meaning, omissions, negation, names and numbers manually, and listen to the matching clip. Evaluate subtitle timing and readability separately.
- rtf: completed fresh job wallMs divided by audioMs. Less than 1 indicates processing faster than the media duration. firstPlayableMs is latency to the persisted playable prefix, not time from user tap. sampledPssMaxKb is a sampled maximum, not continuous peak. NA/unavailable values are blank, not zero. Stage durations can overlap; do not add them together.
- Compare like-for-like clip/source/device/build groups. Review failures separately. Do not rank a failed or unsupported run as a fast success. No automatic acceptance, threshold, score weighting or model freeze.

The existing Tiny benchmark and approval flow are unchanged. Unit tests exercise synthetic reference strings and logs only. Actual eight-model accuracy and performance remain a device qualification step.

## App-exported field evidence (recommended)

For a completed Arabic-target job, open Results & Subtitle Editor and select **Export field evidence JSON (includes text)**. Export immediately after processing, before any manual retranslation. This explicitly requested local SAF file contains the saved original and Arabic cue text (not user-edited overrides), cue time bounds, job token, model/engine, model checksum if available, profile/preprocessing versions, source/target and track index. It excludes media URI, title and fingerprint. It is separate from the privacy-safe runtime log. It represents the saved reconciled machine cues, not raw ASR windows or a guarantee that no retranslation previously occurred. Do not share sensitive text unless you choose to.

For completed attempts you may replace the two observed-text file keys `transcript` and `arabic` with `"evidence": "base-en-1-evidence.json"` in a run entry. Keep both reference-text files, the corresponding one-attempt TXT log and the original test conditions. The comparator matches job token, model, languages and duration, validates chronological cue bounds and uses original/Arabic fields separately; null Arabic fields count as missing text, not a substituted original. A matched job token is not proof of identical audio or an unmodified run. The reference text and evidence size cap remains 512 KiB; the diagnostic log input cap now accommodates the two 1 MiB files plus header. Neither file is uploaded automatically. Failed or cancelled jobs use logs as before.

## Consolidated qualification report

The default CSV retains individual attempts and every numeric PROCESS_END stage/resource field. To summarize repeated runs, give each run an explicit `"cohort": "phone1-build1-cold"` label (ASCII letters, digits, dots, underscores or hyphens, up to 64 characters). The label is an operator assertion of comparable conditions: device, app build, track, model configuration for that model, VAD and translation packs, thermal/power setup and cold/warm state. Use a different label whenever conditions change. Never label unrelated runs as comparable. The tool cannot independently verify these physical conditions.

```sh
python3 scripts/reference_field_benchmark.py /path/to/benchmark.json > attempts.csv
python3 scripts/reference_field_benchmark.py /path/to/benchmark.json --summary > summary.csv
```

Each summary row represents one cohort, clip, source setting and model. It reports attempt/completed/failed/cancelled counts, completion ratio, weighted WER/CER from summed edit and reference counts, and the available-sample count, median and maximum of each completed-run numeric metric. Failed and cancelled attempts remain in the denominator but never contribute success-only speed, resource or text scores. Missing measurements remain blank; a zero observation count does not mean zero duration or memory. Exactly copied log contents are rejected even if renamed; the operator must still avoid modified/re-exported duplicates. The repetition flag requires at least three completed attempts, not three submissions, and is not model approval. Ratios are fractions, not percentages. Summary reports only observed combinations, never invents missing model results. Compare rows only within the same cohort, clip and source; review the individual attempts and semantic translation/timing quality before accepting any model. No automatic winner or runtime configuration change.

### Field qualification gate

Start with an English speech clip and an Arabic speech clip with independently checked original text and reference Arabic text. First collect one attempt per supported model/language pair to identify blocking failures (seven English and six Arabic combinations); then repeat eligible runs three times, including failed/cancelled logs, before evaluating the repetition flag. Test automatic Whisper language selection separately. Export the TXT diagnostics even on failure and the optional JSON evidence on completion before manual retranslation. Record unsupported combinations as not applicable, not failures. On-device measurements and owner review remain required for final approval.
