import json
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "scripts"))
import ci_paths


class TestCiPaths(unittest.TestCase):
    def test_docs_only_skips_builds_and_tests(self):
        result = ci_paths.classify(["README.md", "docs/architecture.md", "LICENSE"])
        self.assertEqual(
            result,
            {"test": False, "macos": False, "linux": False, "windows": False, "android": False},
        )
        self.assertEqual(json.loads(ci_paths.build_matrix_json(result)), [])

    def test_platform_bundle_script_selects_single_os(self):
        self.assertEqual(
            ci_paths.classify(["scripts/bundle-macos.sh"]),
            {"test": False, "macos": True, "linux": False, "windows": False, "android": False},
        )
        self.assertEqual(
            ci_paths.classify(["scripts/bundle-linux.sh"]),
            {"test": False, "macos": False, "linux": True, "windows": False, "android": False},
        )
        self.assertEqual(
            ci_paths.classify(["scripts/bundle-windows.ps1"]),
            {"test": False, "macos": False, "linux": False, "windows": True, "android": False},
        )

    def test_android_only_changes_select_android(self):
        for path in ("android/app/build.gradle.kts", "scripts/sync-android-assets.py"):
            result = ci_paths.classify([path])
            self.assertEqual(
                result,
                {"test": False, "macos": False, "linux": False, "windows": False, "android": True},
            )
            self.assertEqual(json.loads(ci_paths.build_matrix_json(result)), [])

    def test_android_crate_change_selects_test_and_android(self):
        result = ci_paths.classify(["crates/amuseic-android/src/lib.rs"])
        self.assertEqual(
            result,
            {"test": True, "macos": False, "linux": False, "windows": False, "android": True},
        )
        self.assertEqual(json.loads(ci_paths.build_matrix_json(result)), [])

    def test_crates_change_selects_all(self):
        result = ci_paths.classify(["crates/amuseic-app/src/main.rs"])
        self.assertEqual(
            result,
            {"test": True, "macos": True, "linux": True, "windows": True, "android": True},
        )
        self.assertEqual(len(json.loads(ci_paths.build_matrix_json(result))), 6)

    def test_release_workflow_change_skips_ci_builds(self):
        result = ci_paths.classify([
            ".github/workflows/nightly.yml",
            ".github/workflows/release.yml",
            ".github/workflows/reusable-android.yml",
        ])
        self.assertEqual(
            result,
            {"test": False, "macos": False, "linux": False, "windows": False, "android": False},
        )

    def test_unknown_path_runs_all(self):
        result = ci_paths.classify(["some/new/file.txt"])
        self.assertEqual(
            result,
            {"test": True, "macos": True, "linux": True, "windows": True, "android": True},
        )


if __name__ == "__main__":
    unittest.main()
