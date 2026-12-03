# Verified native import directory

Files from the **TransVibe-so-** repository enter this directory only after a GitHub Actions build and verified Pull Request.

Expected layout:
- `app/libs/arm64-v8a/libtransvibe_whisper.so` (Android ARM64, API 26, real JNI).
- Optional `app/libs/*.aar` for independently validated Sherpa-ONNX Android packages.
- `app/libs/native-provenance.json`: builder run id, Android source commit, JNI source SHA-256, binary SHA-256, upstream whisper commit.

Never place model weights, secrets or phone logs in this directory. Duplicate SO copies from AAR are rejected. CI must fail closed on absent/incompatible native artifacts for production release.

## Pinned Sherpa runtime (ASR speed foundation)

CI provisions the official CPU-only `sherpa-onnx-1.13.5.aar` with `python3 tools/provision_sherpa_runtime.py` before JVM tests and signed packaging. The upstream release SHA-256, expected size, required API classes, ARM64 ELF and 16 KiB load alignment are verified. The binary is included in the generated Code On The Go source ZIP and APKs, not checked into Git; keep the AAR intact. Moonshine English and Silero VAD model weights remain external. This dependency gate does not certify inference, model acceptance, or speed.
