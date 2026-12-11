# Reference field benchmark (eight ASR models)

This is an offline desktop comparison helper, separate from the existing on-device Tiny thread benchmark. It never starts inference, downloads models, modifies projects, or approves a model. It reads manually collected, unedited text references and exported runtime diagnostics. The resulting CSV contains aggregate counts and measurements, not transcript contents. Use Python 3; no third-party packages.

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
