"""Exercise the bounded dependency retry with simulated failures, no network."""
from pathlib import Path
import os
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[2]
SCRIPT = ROOT / "tools/retry_gradle_resolution.sh"
WORKFLOW = ROOT / ".github/workflows/android-ci.yml"


class GradleResolutionRetryTest(unittest.TestCase):
    def run_fake(self, mode):
        with tempfile.TemporaryDirectory() as temp:
            temp = Path(temp)
            fake = temp / "fake-gradle"
            fake.write_text("""#!/usr/bin/env bash
set -eu
n=0
if [ -f "$COUNT_FILE" ]; then n=$(cat "$COUNT_FILE"); fi
n=$((n+1))
echo "$n" > "$COUNT_FILE"
case "$MODE" in
    once) if [ "$n" -gt 1 ]; then echo 'BUILD SUCCESSFUL'; exit 0; fi ;;
    compiler) echo 'Kotlin compiler failure'; exit 7 ;;
    success) echo 'BUILD SUCCESSFUL'; exit 0 ;;
esac
echo "Could not GET 'https://repo.maven.apache.org/maven2/example.pom'. Received status code 429 from server: Too Many Requests"
exit 9
""")
            sleep = temp / "sleep"
            sleep.write_text('#!/bin/sh\nprintf "%s\\n" "$1" >> "$SLEEP_FILE"\n')
            for path in (fake, sleep):
                path.chmod(0o755)
            count = temp / "count"
            delays = temp / "delays"
            env = dict(os.environ, PATH=str(temp) + os.pathsep + os.environ["PATH"],
                       COUNT_FILE=str(count), SLEEP_FILE=str(delays), MODE=mode)
            proc = subprocess.run(["bash", str(SCRIPT), str(fake)],
                                  env=env, text=True, capture_output=True, timeout=15)
            return proc.returncode, int(count.read_text()), delays.read_text().splitlines() if delays.exists() else []

    def test_transient_rate_limit_recovers(self):
        self.assertEqual(self.run_fake("once"), (0, 2, ["15"]))

    def test_persistent_rate_limit_fails_closed(self):
        self.assertEqual(self.run_fake("always"), (9, 4, ["15", "30", "60"]))

    def test_real_compiler_failure_never_retried_or_masked(self):
        self.assertEqual(self.run_fake("compiler"), (7, 1, []))

    def test_success_never_retried(self):
        self.assertEqual(self.run_fake("success"), (0, 1, []))

    def test_tests_first_and_all_variants_use_retry(self):
        source = WORKFLOW.read_text()
        for task in (":app:testDebugUnitTest", ":app:assemblePreview", ":app:assembleRelease"):
            line = next(line for line in source.splitlines()
                        if line.strip().startswith("bash tools/retry_gradle_resolution.sh") and task in line)
            self.assertIn("./gradlew --no-daemon", line)
        self.assertIn("needs: [source-gate, unit-tests, native-compat]", source)
        self.assertIn("needs: [source-gate, unit-tests, native-compat, signed-apks]", source)


if __name__ == "__main__":
    unittest.main()
