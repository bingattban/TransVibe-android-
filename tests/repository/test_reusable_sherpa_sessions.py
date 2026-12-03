"""Source integration checks complement mock lifecycle JVM tests."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[2]
BASE = ROOT / "app/src/main/java/com/transvibe/app"


class ReusableSherpaSessions(unittest.TestCase):
    def test_pinned_recognizer_abi_and_cleanup(self):
        bridge = (BASE / "nativebridge/SherpaNativeBridge.kt").read_text()
        session = (BASE / "nativebridge/ReusableRecognizerSession.kt").read_text()
        self.assertIn("getDeclaredConstructor(AssetManager::class.java, configCls)", bridge)
        self.assertIn("Session(ReusableRecognizerSession(recognizer, backend))", bridge)
        self.assertIn('getMethod("getLang")', bridge)
        self.assertIn("finally {", session)
        self.assertIn("backend.releaseStream(stream)", session)
        self.assertIn("backend.releaseRecognizer(rec)", session)
        self.assertIn("active = null", session)

    def test_arabic_and_sensevoice_reuse_and_keep_distinct_profiles(self):
        ar = (BASE / "asr/MoonshineArabicEngine.kt").read_text()
        sv = (BASE / "asr/SenseVoiceEngine.kt").read_text()
        self.assertIn('openSession(installedPath, true, profile.defaultThreads, "ar")', ar)
        self.assertIn("if (session == null)", sv)
        self.assertIn("sessionLanguage != requested", sv)
        for source in (ar, sv):
            self.assertIn("recognizer.transcribe(", source)
            self.assertIn("old?.close()", source)
            self.assertNotIn("transcribeWithSherpaReflection(", source)
        self.assertIn('setOf("ar")', ar)
        self.assertIn('setOf("zh", "yue", "en", "ja", "ko")', sv)
        self.assertIn('requested.takeIf { it != "auto" }', sv)

if __name__ == "__main__":
    unittest.main()
