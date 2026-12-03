"""Keep the HTTP 429 fix limited to the official Commons dependency family."""
from pathlib import Path
import re
import unittest

ROOT = Path(__file__).resolve().parents[2]


class CommonsMavenMirror(unittest.TestCase):
    def test_dependency_mirror_uses_https_and_exact_module_filters(self):
        source = (ROOT / "settings.gradle.kts").read_text(encoding="utf-8")
        plugins, deps = source.split("dependencyResolutionManagement {", 1)
        url = "https://maven-central.storage-download.googleapis.com/maven2/"
        self.assertNotIn(url, plugins)
        self.assertIn("exclusiveContent {", deps)
        self.assertIn('url = uri("' + url + '")', deps)
        self.assertLess(deps.index("google()"), deps.index("exclusiveContent {"))
        self.assertLess(deps.index("exclusiveContent {"), deps.index("mavenCentral()"))
        self.assertEqual(set(re.findall(r'includeModule\("([^"]+)", "([^"]+)"\)', deps)), {
            ("org.apache.commons", "commons-compress"),
            ("org.apache.commons", "commons-lang3"),
            ("org.apache.commons", "commons-parent"),
            ("commons-io", "commons-io"),
            ("commons-codec", "commons-codec"),
            ("org.apache", "apache"),
            ("org.junit", "junit-bom"),
        })
        self.assertNotIn("includeGroup(", deps)
        self.assertIn('flatDir { dirs("app/libs") }', deps)
        self.assertIn("RepositoriesMode.FAIL_ON_PROJECT_REPOS", deps)

    def test_no_dependency_downgrade_or_test_gate_bypass(self):
        versions = (ROOT / "gradle/libs.versions.toml").read_text(encoding="utf-8")
        self.assertIn('commonsCompress = "1.28.0"', versions)
        workflow = (ROOT / ".github/workflows/android-ci.yml").read_text(encoding="utf-8")
        self.assertIn("needs: [source-gate, unit-tests, native-compat]", workflow)
        for task in (":app:testDebugUnitTest", ":app:assemblePreview", ":app:assembleRelease"):
            self.assertIn(task, workflow)
        self.assertTrue((ROOT / "app/src/test/java/com/transvibe/app/TarBz2SecurityValidatorTest.kt").is_file())


if __name__ == "__main__":
    unittest.main()
