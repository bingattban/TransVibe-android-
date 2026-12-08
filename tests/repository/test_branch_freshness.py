from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[2]

class BranchFreshnessContract(unittest.TestCase):
    def test_branch_freshness_precedes_regression_and_build(self):
        workflow = (ROOT / ".github/workflows/android-ci.yml").read_text()
        source = workflow.split("\n  source-gate:\n", 1)[1].split("\n  unit-tests:\n", 1)[0]
        self.assertIn("fetch-depth: 0", source)
        self.assertIn("git fetch --no-tags origin +refs/heads/main:refs/remotes/origin/main", source)
        self.assertIn('git merge-base --is-ancestor origin/main "$EXPECTED_SHA"', source)
        self.assertLess(source.index("Require development head"), source.index("Regression suite"))
        self.assertIn("needs: [source-gate, unit-tests, native-compat]", workflow)

    def test_merge_rechecks_freshness_and_never_bypasses_protection(self):
        workflow = (ROOT / ".github/workflows/android-ci.yml").read_text()
        job = workflow.split("\n  auto-merge:\n", 1)[1]
        self.assertLess(job.index("compare/main...$EXPECTED_SHA"), job.index("gh pr merge"))
        self.assertIn('test "$behind" = 0', job)
        self.assertIn('--squash --match-head-commit "$EXPECTED_SHA"', job)
        self.assertNotIn("--admin", job)

if __name__ == "__main__":
    unittest.main()
