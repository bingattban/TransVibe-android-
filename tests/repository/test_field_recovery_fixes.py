from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[2] / "app/src/main/java/com/transvibe/app"

class FieldRecoveryFixes(unittest.TestCase):
    def test_installer_and_runtime_share_moonshine_validation(self):
        lifecycle = (ROOT / "models/ModelLifecycleManager.kt").read_text()
        bridge = (ROOT / "nativebridge/SherpaNativeBridge.kt").read_text()
        resolver = (ROOT / "models/MoonshineArabicAssets.kt").read_text()
        self.assertIn("MoonshineArabicAssets.resolve(dir)", lifecycle)
        self.assertIn("MoonshineArabicAssets.resolve(dir)", bridge)
        self.assertIn('setOf("onnx", "ort")', resolver)
        self.assertIn("setMergedDecoder", bridge)
        self.assertNotIn("Incomplete Moonshine bundle", lifecycle)

    def test_whisper_batching_is_shared_and_resume_versioned(self):
        s = (ROOT / "processing/ProcessingOrchestrator.kt").read_text()
        r = (ROOT / "processing/VerifiedRangeExecutor.kt").read_text()
        self.assertIn("WhisperSpeechBatching.group(profile.modelId, decision.regions", s)
        self.assertIn("WhisperSpeechBatching.group(profile.modelId, admission.regions", r)
        self.assertIn("WhisperSpeechBatching.group(profile.modelId, decision.regions, profile.maxChunkDurationMs, sourceLang)", s)
        self.assertIn("WhisperSpeechBatching.group(profile.modelId, admission.regions, profile.maxChunkDurationMs, job.sourceLanguageSetting)", r)
        self.assertIn("admissionStats.recordGrouping(decision.regions.size, grouped.size)", s)
        self.assertEqual(s.count("WhisperSpeechBatching.preprocessingVersion(model.modelId)"), 2)
        self.assertIn("asrEngine.transcribe(seg, sourceLang).getOrThrow()", s)

    def test_missing_pack_is_not_displayed_as_media_inspection_failure(self):
        s = (ROOT / "presentation/screens/ProcessingScreen.kt").read_text()
        self.assertIn('progress.stageLabel.startsWith("Translation", ignoreCase = true) -> 3', s)
        self.assertIn("TRANSLATION_PACK_MISSING", s)

if __name__ == "__main__":
    unittest.main()
