import json
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "scripts"))
import ci_paths


class TestCiPaths(unittest.TestCase):
    def test_docs_only_skips_builds_and_tests(self):
        result = ci_paths.classify(["README.md", "docs/architecture.md", "LICENSE"])
        self.assertEqual(result, {"test": False, "macos": False, "linux": False, "windows": False})
        self.assertEqual(json.loads(ci_paths.build_matrix_json(result)), [])

    def test_platform_bundle_script_selects_single_os(self):
        self.assertEqual(
            ci_paths.classify(["scripts/bundle-macos.sh"]),
            {"test": False, "macos": True, "linux": False, "windows": False},
        )
        self.assertEqual(
            ci_paths.classify(["scripts/bundle-linux.sh"]),
            {"test": False, "macos": False, "linux": True, "windows": False},
        )
        self.assertEqual(
            ci_paths.classify(["scripts/bundle-windows.ps1"]),
            {"test": False, "macos": False, "linux": False, "windows": True},
        )

    def test_crates_change_selects_all(self):
        result = ci_paths.classify(["crates/amuseic-app/src/main.rs"])
        self.assertEqual(result, {"test": True, "macos": True, "linux": True, "windows": True})
        self.assertEqual(len(json.loads(ci_paths.build_matrix_json(result))), 5)

    def test_push_leaves_macos_to_nightly(self):
        everything_else = {"test": True, "macos": False, "linux": True, "windows": True}
        self.assertEqual(ci_paths.select("push", ["Cargo.toml"]), everything_else)
        self.assertEqual(ci_paths.select("push", None), everything_else)

    def test_other_events_build_macos(self):
        self.assertTrue(ci_paths.select("pull_request", ["Cargo.toml"])["macos"])
        self.assertTrue(ci_paths.select("workflow_dispatch", None)["macos"])

    def test_macos_uses_one_runner_for_both_architectures(self):
        matrix = json.loads(ci_paths.build_matrix_json(ci_paths.classify(["scripts/bundle-macos.sh"])))
        self.assertEqual(matrix, [{"name": "macOS", "os": "xcode-27", "extra_target": "x86_64-apple-darwin"}])

    def test_release_workflow_change_skips_ci_builds(self):
        result = ci_paths.classify([".github/workflows/nightly.yml", ".github/workflows/release.yml"])
        self.assertEqual(result, {"test": False, "macos": False, "linux": False, "windows": False})

    def test_unknown_path_runs_all(self):
        result = ci_paths.classify(["some/new/file.txt"])
        self.assertEqual(result, {"test": True, "macos": True, "linux": True, "windows": True})


if __name__ == "__main__":
    unittest.main()
