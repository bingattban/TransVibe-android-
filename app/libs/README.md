# Verified native import directory

Files from the **TransVibe-so-** repository enter this directory only after a GitHub Actions build and verified Pull Request.

Expected layout:
- `app/libs/arm64-v8a/libtransvibe_whisper.so` (Android ARM64, API 26, real JNI).
- `app/libs/sherpa-onnx-1.13.5.aar` (official verified Sherpa-ONNX Android runtime, checked into Git).
- `app/libs/native-provenance.json`: builder run id, Android source commit, JNI source SHA-256, binary SHA-256, upstream whisper commit.

Never place model weights, secrets or phone logs in this directory. Duplicate SO copies from AAR are rejected. CI must fail closed on absent/incompatible native artifacts for production release.

## Pinned Sherpa runtime (ASR speed foundation)

CI verifies the checked-in official CPU-only `sherpa-onnx-1.13.5.aar` with `python3 tools/provision_sherpa_runtime.py --verify-only` before JVM tests and signed packaging; no runtime download is needed. The upstream release SHA-256, expected size, required API classes, ARM64 ELF and 16 KiB load alignment are verified. The binary is tracked in Git and included in normal GitHub Download ZIP, generated Code On The Go source ZIP and APKs. Keep the AAR intact and do not add a separate ONNX Runtime. See licenses/ for source and license information. Moonshine English and Silero VAD model weights remain external. This dependency gate does not certify inference, model acceptance, or speed.

## TAR.BZ2 model import foundation

Apache Commons Compress 1.28.0 (Apache-2.0, Maven Central) provides streaming TAR/BZip2 extraction. The new extractor is covered by JVM tests for malicious paths, duplicate entries, symlinks, truncated archives, expansion limits and cancellation. It is a prerequisite for the next model catalog/lifecycle stage; no archive or model weight is committed or bundled, and the existing seven model definitions are unchanged.
