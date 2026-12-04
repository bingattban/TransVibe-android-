"""Test the dependency gate without downloading third-party binaries."""
import importlib.util
from pathlib import Path
import struct
import tempfile
import unittest
from unittest import mock

ROOT = Path(__file__).resolve().parents[2]
spec = importlib.util.spec_from_file_location("sherpa_runtime", ROOT / "tools/provision_sherpa_runtime.py")
runtime = importlib.util.module_from_spec(spec)
spec.loader.exec_module(runtime)


def elf(machine=183, alignment=16384):
    data = bytearray(128)
    data[:7] = b"\x7fELF\x02\x01\x01"
    struct.pack_into("<HH", data, 16, 3, machine)
    struct.pack_into("<Q", data, 32, 64)
    struct.pack_into("<HH", data, 54, 56, 1)
    struct.pack_into("<IIQQQQQQ", data, 64, 1, 5, 0, 0, 0, 128, 128, alignment)
    return data


class SherpaRuntimeGate(unittest.TestCase):
    def test_arm64_16k(self):
        runtime.validate_elf(elf())
        for bad in (elf(machine=62), elf(alignment=4096), elf()[:100], b"not ELF"):
            with self.assertRaises(ValueError):
                runtime.validate_elf(bad)

    def test_wrong_digest_rejected(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / runtime.NAME
            path.write_bytes(b"bad")
            with mock.patch.object(runtime, "SIZE", 3):
                with self.assertRaisesRegex(ValueError, "SHA-256"):
                    runtime.verify(path)

    def test_checked_in_archive_is_exact_official_runtime(self):
        path = ROOT / "app" / "libs" / runtime.NAME
        self.assertEqual([path], list(path.parent.glob("sherpa-onnx-*.aar")))
        self.assertEqual(path, runtime.verify(path))

    def test_workflow_provisions_before_gradle_and_packages_aar(self):
        workflow = (ROOT / ".github/workflows/android-ci.yml").read_text()
        self.assertEqual(workflow.count("python3 tools/provision_sherpa_runtime.py --verify-only"), 2)
        for job, target in (("unit-tests:", ":app:testDebugUnitTest"), ("signed-apks:", ":app:assemblePreview")):
            body = workflow.split("  " + job, 1)[1]
            self.assertLess(body.index("python3 tools/provision_sherpa_runtime.py --verify-only"), body.index(target))
        self.assertIn("git ls-files --error-unmatch app/libs/sherpa-onnx-1.13.5.aar", workflow)
        self.assertIn("git archive --format=zip --output=TransVibe-CodeOnTheGo-source.zip HEAD", workflow)
        self.assertNotIn("zip -q TransVibe-CodeOnTheGo-source.zip", workflow)
        self.assertIn("needs: [source-gate, unit-tests, native-compat]", workflow)


if __name__ == "__main__":
    unittest.main()
