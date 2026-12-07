"""Post-merge dispatch must tolerate transient errors but never hide exhaustion."""
from pathlib import Path
import os
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[2]
SCRIPT = ROOT / "tools/dispatch_post_merge_build.sh"
SHA = "a" * 40

class PostMergeDispatchContract(unittest.TestCase):
    def run_fake(self, mode):
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp)
            gh = path / "gh"
            gh.write_text("""#!/bin/bash
set -eu
case "$1 $2" in
"run list")
    if [[ "$MODE" == existing ]]; then echo true; else echo false; fi ;;
"api repos/example/repo/branches/main")
    if [[ "$MODE" == wrong_head ]]; then echo wrong; else echo "$MERGED_MAIN_SHA"; fi ;;
"workflow run")
    n=0
    if [[ -f "$COUNTER" ]]; then n=$(cat "$COUNTER"); fi
    n=$((n+1))
    echo "$n" > "$COUNTER"
    if [[ "$MODE" == retry && "$n" == 2 ]]; then exit 0; fi
    echo 'HTTP 500: Failed to run workflow dispatch' >&2
    exit 1 ;;
*) exit 2 ;;
esac
""")
            gh.chmod(0o755)
            sleep = path / "sleep"
            sleep.write_text("#!/bin/sh\nexit 0\n")
            sleep.chmod(0o755)
            counter = path / "count"
            env = dict(os.environ, PATH=str(path) + os.pathsep + os.environ["PATH"],
                       GITHUB_REPOSITORY="example/repo", MERGED_MAIN_SHA=SHA,
                       MODE=mode, COUNTER=str(counter))
            result = subprocess.run(["bash", str(SCRIPT)], env=env, text=True,
                                    capture_output=True, timeout=15)
            return result, int(counter.read_text()) if counter.exists() else 0

    def test_retry_transient_dispatch_failure(self):
        result, count = self.run_fake("retry")
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)
        self.assertEqual(count, 2)

    def test_existing_exact_build_not_dispatched_twice(self):
        result, count = self.run_fake("existing")
        self.assertEqual(result.returncode, 0)
        self.assertEqual(count, 0)

    def test_exhaustion_remains_failure(self):
        result, count = self.run_fake("fail")
        self.assertNotEqual(result.returncode, 0)
        self.assertEqual(count, 3)

    def test_wrong_main_sha_never_dispatched(self):
        result, count = self.run_fake("wrong_head")
        self.assertNotEqual(result.returncode, 0)
        self.assertEqual(count, 0)

    def test_merge_gate_and_idempotent_retry(self):
        s = (ROOT / ".github/workflows/android-ci.yml").read_text()
        for token in ('needs: [source-gate, unit-tests, native-compat, signed-apks]',
                      'if [ "$(jq -r .merged <<< "$pr")" != true ]; then',
                      'gh pr merge "$PR_NUMBER" -R "$GITHUB_REPOSITORY" --squash --match-head-commit "$EXPECTED_SHA"',
                      'test "$(jq -r .merged <<< "$pr")" = true',
                      'MERGED_MAIN_SHA=$merged_sha', 'bash tools/dispatch_post_merge_build.sh'):
            self.assertIn(token, s)

if __name__ == "__main__":
    unittest.main()
