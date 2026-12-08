from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[2]

class PostMergeCheckoutContract(unittest.TestCase):
    def test_dispatch_helper_exists_and_exact_merge_is_checked_out(self):
        workflow = (ROOT / ".github/workflows/android-ci.yml").read_text()
        job = workflow.split("\n  auto-merge:\n", 1)[1]
        merge = job.index("echo \"MERGED_MAIN_SHA=$merged_sha\"")
        checkout = job.index("- name: Checkout verified merged commit for dispatch helper")
        dispatch = job.index("- name: Trigger post-merge build against merged main SHA")
        self.assertLess(merge, checkout)
        self.assertLess(checkout, dispatch)
        step = job[checkout:dispatch]
        self.assertIn("uses: actions/checkout@v4", step)
        self.assertIn("ref: ${{ env.MERGED_MAIN_SHA }}", step)
        self.assertIn("persist-credentials: false", step)
        self.assertIn("run: bash tools/dispatch_post_merge_build.sh", job[dispatch:])
        self.assertTrue((ROOT / "tools/dispatch_post_merge_build.sh").is_file())

if __name__ == "__main__":
    unittest.main()
