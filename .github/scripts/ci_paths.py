"""Select CI checks from a Git diff. Unknown paths run every check."""

import json
import os
import subprocess

CHECKS = ("test", "macos", "linux", "windows")
ALL_CHECKS = set(CHECKS)

BUILD_MATRIX = (
    ("macos", {"name": "macOS", "os": "xcode-27", "extra_target": "x86_64-apple-darwin"}),
    ("linux", {"name": "Linux x86_64", "os": "ubuntu-26.04"}),
    ("linux", {"name": "Linux aarch64", "os": "ubuntu-26.04-arm"}),
    ("windows", {"name": "Windows x64", "os": "windows-latest"}),
    ("windows", {"name": "Windows arm64", "os": "windows-11-arm"}),
)

DOCS_ONLY_FILES = {
    "LICENSE",
    "NOTICE",
    "ISSUES.md",
    ".gitignore",
    ".DS_Store",
}


def classify(paths: list[str]) -> dict[str, bool]:
    selected: set[str] = set()
    for path in paths:
        if path.startswith(("docs/", "reference/")) or path.endswith(".md") or path in DOCS_ONLY_FILES:
            continue
        if path == "scripts/bundle-macos.sh":
            selected.add("macos")
        elif path == "scripts/bundle-linux.sh":
            selected.add("linux")
        elif path == "scripts/bundle-windows.ps1":
            selected.add("windows")
        elif path == "scripts/convert_htdemucs_coreml.py":
            continue
        elif path in (
            ".github/workflows/release.yml",
            ".github/workflows/nightly.yml",
            ".github/workflows/reusable-bundle.yml",
        ):
            continue
        elif path.startswith((
            ".github/workflows/ci.yml",
            ".github/actions/",
            ".github/scripts/",
            ".github/tests/",
            "crates/",
            ".cargo/",
            "assets/",
        )) or path in ("Cargo.toml", "Cargo.lock", "build.sh", "build.ps1"):
            selected.update(ALL_CHECKS)
        else:
            selected.update(ALL_CHECKS)
    return {name: name in selected for name in CHECKS}


def select(event_name: str, paths: list[str] | None) -> dict[str, bool]:
    """Pass None for paths when the diff is unknown, which selects every check."""
    result = {name: True for name in CHECKS} if paths is None else classify(paths)
    # Nightly bundles both macOS architectures on the same push, and macOS runners are scarce.
    if event_name == "push":
        result["macos"] = False
    return result


def changed_paths(base: str, head: str) -> list[str]:
    data = subprocess.check_output(
        ["git", "diff", "--no-renames", "--name-only", "-z", base, head]
    )
    return data.decode().strip("\0").split("\0") if data else []


def build_matrix_json(result: dict[str, bool]) -> str:
    entries = [entry for key, entry in BUILD_MATRIX if result.get(key)]
    return json.dumps(entries)


def main() -> None:
    event_name = os.environ.get("EVENT_NAME", "")
    base = os.environ.get("DIFF_BASE", "")
    head = os.environ.get("DIFF_HEAD", "HEAD")

    zero_sha = "0" * 40
    paths = None
    if event_name != "workflow_dispatch" and base and base != zero_sha:
        try:
            paths = changed_paths(base, head)
        except subprocess.CalledProcessError:
            pass
    result = select(event_name, paths)

    any_build = any(result[p] for p in ("macos", "linux", "windows"))
    matrix_json = build_matrix_json(result)

    output_path = os.environ.get("GITHUB_OUTPUT")
    lines = [
        *(f"{k}={'true' if v else 'false'}" for k, v in result.items()),
        f"any_build={'true' if any_build else 'false'}",
        f"build_matrix={matrix_json}",
    ]
    if output_path:
        with open(output_path, "a", encoding="utf-8") as f:
            f.write("\n".join(lines) + "\n")
    else:
        print("\n".join(lines))


if __name__ == "__main__":
    main()
