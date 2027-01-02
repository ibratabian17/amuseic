# Contributing to AMuseic

Thanks for your interest in improving AMuseic. This guide covers the local
development workflow and the information that helps maintainers review a
change.

## Development setup

AMuseic is a Rust 2024 workspace powering a Qt 6/QML desktop application and a Kotlin / Jetpack Compose Android application. Install:

- Rust and Cargo with Rust 2024 edition support.
- CMake 3.24+ and a C++20 compiler (and platform WebView/system headers on Linux; see [Installation](docs/installation.md)).
- **Desktop:** Qt 6.7 or newer (**6.12** recommended), including Qt Quick/QML, Qt Multimedia, Qt SVG, and Qt Shader Tools (`qmake6` / `qmake` and `qsb`).
- **Android (optional):** Android SDK, Android NDK, JDK 17+ (or Android Studio JBR), Python 3, `cargo-ndk`, and Rust targets `aarch64-linux-android`, `armv7-linux-androideabi`, & `x86_64-linux-android` (plus `adb` and `scrcpy` for `./build.sh run --target=android`).

Run the prerequisite check:

```sh
./build.sh doctor        # macOS / Linux
```

```powershell
.\build.ps1 doctor       # Windows (Developer PowerShell for VS 2022)
```

When Qt tools are not found automatically, set their paths:

```sh
QMAKE=/path/to/qmake6 QSB_PATH=/path/to/qsb ./build.sh build
```

```powershell
$env:QMAKE = "C:\Qt\6.12.0\msvc2022_64\bin\qmake.exe"
$env:QSB_PATH = "C:\Qt\6.12.0\msvc2022_64\bin\qsb.exe"
.\build.ps1 build
```

For full per-platform setup instructions (macOS Apple Silicon & Intel, Linux
distros + `aqtinstall`, Windows x64 & arm64, and Android / Android TV), see
[docs/installation.md](docs/installation.md). `.github/workflows/` runs
automated CI, nightly prereleases, and tagged releases across desktop and
Android.

## Project structure

| Path | Purpose |
|---|---|
| `crates/amuseic-app` | `AMuseic` binary, Qt/QML UI, Rust-to-QML bridge, and desktop integrations |
| `crates/amuseic-android` | Rust JNI bridge exposing `amuseic-engine` to Android |
| `android/` | Kotlin / Jetpack Compose (Material 3 Expressive) Android & Android TV app |
| `crates/amuseic-engine` | Qt-free headless engine shared by desktop and Android |
| `crates/amuseic-apple-auth` | Native Apple Account authentication and C++ FFI |
| `crates/amuseic-auth-helper` | Desktop Apple Music Web sign-in webview helper |
| `crates/amuseic-api` | Apple Music API client and endpoint models |
| `crates/amuseic-musickit` | Account/session state, player controller and queue |
| `crates/amuseic-playback` | Streaming, decoding, audio processing and media controls |
| `crates/amuseic-lyrics` | Lyrics parsing, synchronization, romanization and renderers |
| `crates/amuseic-core` | Shared models, routing, artwork and internationalization |
| `assets/` | Icons, localization resources and keyboard artwork |
| `bundle/`, `scripts/` | Desktop bundle metadata, Android asset sync, and build helpers |
| `docs/` | User guides and architecture documentation |

## Code style

- Format Rust changes with `cargo fmt --all`.
- Check formatting with `cargo fmt --all -- --check`.
- Run Clippy with `cargo clippy --workspace --all-targets -- -D warnings`.
- Follow the surrounding Rust, QML and C++ conventions. Keep changes focused
  and avoid adding comments for self-explanatory code.
- Add or update tests for behavior changes. For user-facing changes, update the
  directly related guide.

## Tests and checks

The repository build helpers provide:

```sh
./build.sh test
./build.sh check
./build.sh android --benchmark      # full Android build (Rust JNI + asset sync + R8 APK)
./build.sh android-apk --benchmark  # Kotlin/Compose-only rebuild without recompiling Rust
./build.sh run --target=android --benchmark --layout=tv  # install & launch on device via scrcpy
```

```powershell
.\build.ps1 test
.\build.ps1 check
```

On macOS/Linux, `./build.sh test` runs unit tests across `amuseic-core`,
`amuseic-api`, `amuseic-lyrics`, `amuseic-musickit`, `amuseic-playback`,
`amuseic-engine`, `amuseic-android`, and `amuseic-auth-helper` (plus
`amuseic-app` when Qt 6 is found). `./build.sh check` checks `amuseic-app`,
`amuseic-auth-helper`, `amuseic-engine`, and `amuseic-android` and runs
`qmllint` when installed. Review `qmllint` output directly rather than relying
only on its exit code.

For targeted Rust tests, use Cargo, for example:

```sh
cargo test -p amuseic-core
cargo test -p amuseic-api
cargo test -p amuseic-lyrics
cargo test -p amuseic-musickit
cargo test -p amuseic-playback
cargo test -p amuseic-engine
cargo test -p amuseic-android
cargo test -p amuseic-auth-helper
```

In a linked git worktree on macOS or Linux, `build.sh` shares compiled
dependencies with the main checkout and your other worktrees through the main
checkout's `target`. Plain `cargo` commands keep using the worktree's own
`target`. When editing `vendor/kotone-rs`, set `CARGO_BUILD_BUILD_DIR=target` to
turn sharing off, because that crate would otherwise be shared too.

The application depends on Qt build tools. A change to QML should be checked
with the Qt tools available on the target platform.

## Commit messages

Use Conventional Commits where practical:

```text
feat(lyrics): add a lyric display option
fix(queue): preserve current item after reorder
docs: clarify Linux build prerequisites
```

Common types include `feat`, `fix`, `docs`, `refactor`, `test`, `build` and
`chore`. Keep the subject concise and describe the user-facing result where
possible.

## Fork, branch and pull request

1. Fork the repository and create a focused branch from the default branch.
2. Make a small, reviewable change. Keep unrelated formatting or cleanup out of
   the diff.
3. Run the relevant formatter, tests and checks; include the results in your
   pull request.
4. Push your branch and open a pull request against the default branch.
5. Explain the problem and solution, link related issues, and add screenshots
   or a short recording for visible UI changes.

## Pull request checklist

- [ ] The change addresses one clear problem or feature.
- [ ] User-facing behavior and any limitations are documented.
- [ ] Rust is formatted and relevant tests/checks have been run.
- [ ] UI changes include before/after screenshots or a short recording.
- [ ] No credentials, account tokens, personal data or generated model files
  are included.
- [ ] New dependencies and platform-specific behavior are explained.

## Reporting bugs and requesting features

Use the issue templates in `.github/ISSUE_TEMPLATE/`. For a bug, include the
operating system, app/build version, steps to reproduce, expected and actual
behavior, and relevant logs with personal information removed. For a feature
request, describe the user need and a suggested behavior.

Please do not paste Apple account tokens, credentials, private library data or
other secrets into an issue.

## Code of Conduct

Participation in the AMuseic community follows the
[Contributor Covenant, version 2.1](https://www.contributor-covenant.org/version/2/1/code_of_conduct/).
