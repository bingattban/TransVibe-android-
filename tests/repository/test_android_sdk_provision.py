"""Check the pinned SDK provisioning contract and bounded retry using fake tools."""
from pathlib import Path
import os
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[2]
SCRIPT = ROOT / "tools/provision_android_sdk.sh"

class AndroidSdkProvision(unittest.TestCase):
    def run_fake(self, fail_forever=False, already_ready=False):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            sdk = root / "sdk"
            sdkm = sdk / "cmdline-tools/latest/bin/sdkmanager"
            sdkm.parent.mkdir(parents=True)
            counter = root / "attempts"
            bin_dir = root / "bin"
            bin_dir.mkdir()
            sleep = bin_dir / "sleep"
            sleep.write_text("#!/bin/sh\nexit 0\n")
            sleep.chmod(0o755)
            sdkm.write_text("""#!/bin/bash
set -eu
if [[ "$*" == *--licenses* ]]; then exit 0; fi
n=0
if [[ -f "$COUNT_FILE" ]]; then n=$(cat "$COUNT_FILE"); fi
n=$((n+1))
echo "$n" > "$COUNT_FILE"
if [[ "$FAIL_FOREVER" == 1 || "$n" == 1 ]]; then
    echo 'Error on ZipFile unknown archive' >&2
    exit 1
fi
mkdir -p "$ANDROID_HOME/platforms/android-36" "$ANDROID_HOME/ndk/28.2.13676358/toolchains/llvm/prebuilt/linux-x86_64/bin"
echo jar > "$ANDROID_HOME/platforms/android-36/android.jar"
echo 'AndroidVersion.ApiLevel=36' > "$ANDROID_HOME/platforms/android-36/source.properties"
echo 'Pkg.Revision = 28.2.13676358' > "$ANDROID_HOME/ndk/28.2.13676358/source.properties"
touch "$ANDROID_HOME/ndk/28.2.13676358/toolchains/llvm/prebuilt/linux-x86_64/bin/clang"
chmod +x "$ANDROID_HOME/ndk/28.2.13676358/toolchains/llvm/prebuilt/linux-x86_64/bin/clang"
""")
            sdkm.chmod(0o755)
            if already_ready:
                platform = sdk / "platforms/android-36"
                clang = sdk / "ndk/28.2.13676358/toolchains/llvm/prebuilt/linux-x86_64/bin/clang"
                platform.mkdir(parents=True)
                clang.parent.mkdir(parents=True)
                (platform / "android.jar").write_text("jar")
                (platform / "source.properties").write_text("AndroidVersion.ApiLevel=36\n")
                (sdk / "ndk/28.2.13676358/source.properties").write_text("Pkg.Revision = 28.2.13676358\n")
                clang.touch()
                clang.chmod(0o755)
            env = dict(os.environ, ANDROID_HOME=str(sdk), COUNT_FILE=str(counter),
                       FAIL_FOREVER="1" if fail_forever else "0",
                       PATH=str(bin_dir) + os.pathsep + os.environ["PATH"],
                       GITHUB_ENV=str(root / "github-env"))
            result = subprocess.run(["bash", str(SCRIPT)], env=env, capture_output=True,
                                    text=True, timeout=15)
            return result, int(counter.read_text()) if counter.exists() else 0

    def test_retries_corrupted_download(self):
        result, attempts = self.run_fake()
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        self.assertEqual(attempts, 2)

    def test_exhaustion_fails_closed(self):
        result, attempts = self.run_fake(fail_forever=True)
        self.assertNotEqual(result.returncode, 0)
        self.assertEqual(attempts, 3)

    def test_preinstalled_pinned_sdk_does_not_download_again(self):
        result, attempts = self.run_fake(already_ready=True)
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        self.assertEqual(attempts, 0)

    def test_both_ci_jobs_use_same_provisioning_gate(self):
        workflow = (ROOT / ".github/workflows/android-ci.yml").read_text()
        self.assertEqual(workflow.count("bash tools/provision_android_sdk.sh"), 2)
        self.assertIn("needs: [source-gate, unit-tests, native-compat]", workflow)

if __name__ == "__main__":
    unittest.main()
