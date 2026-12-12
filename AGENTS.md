# AGENTS.md

Guardrails and architectural rules for AI coding agents working in **AMuseic** (Rust 2024 workspace + Qt 6 / QML desktop client).

## 1. Workflow & Git Discipline

- **Inspect before editing:** Check `git status` first and preserve any existing uncommitted work. Read the target file, its callers, and connected modules before making changes.
- **One task per change:** Keep each change strictly focused on the requested task. Never include unrelated features, opportunistic refactors, formatting sweeps, or unrequested dependency bumps.
- **Keep docs in sync:** When changing user-facing behavior, settings, keyboard shortcuts, build prerequisites, or crate/rendering architecture, update the directly affected guide under `docs/` (e.g. `docs/features/`, `docs/configuration.md`, `docs/keyboard-shortcuts.md`, `docs/installation.md`, `docs/architecture.md`) or `README.md`. Do not create new standalone doc files unless requested.
- **No autonomous git actions:** Never `git commit`, `git push`, open a PR, merge, or rewrite history without explicit user approval.
- **No hacks or silent fallbacks:** Do not introduce placeholder values, hardcoded fallback defaults (e.g. `"en"` or `"us"` storefront/locale fallbacks when user/system settings exist), or workaround hacks that mask real errors.
- **Minimal, non-obvious comments only:** Across Rust, QML, JS, and C++, never write verbose, narrated, step-by-step, or decorative section-banner comments that restate *what* the code does. Only add brief comments explaining *why* for non-obvious invariants or workarounds, and preserve existing unrelated comments/docstrings (including QML `@style`/`@slot` directives). When writing or cleaning up comments, follow [`skill/deslop.md`](skill/deslop.md).
- **Verify cross-platform impact:** AMuseic targets macOS (`arm64`, `x86_64`), Linux (`x86_64`, `aarch64`), and Windows (`x64`, `arm64`). Gate OS-specific code with `#[cfg(target_os = ...)]` and keep shared paths/APIs portable.

## 2. Crate Boundaries

All 8 workspace crates live under `crates/` (defined in `Cargo.toml`; see `docs/architecture.md`):

| Crate | Owns | Must NOT bleed into |
|---|---|---|
| `amuseic-core` | Shared models, route resolution, artwork URL helpers, i18n (`assets/locales/`) | UI/Qt types or HTTP clients |
| `amuseic-api` | Apple Music HTTP client, endpoints (`src/endpoints/`), response mapping | Playback, UI state, or QML |
| `amuseic-musickit` | Account/session state, player controller, queue, preemption, offline cache/downloads | QML or rendering |
| `amuseic-playback` | Native HLS, decoding, FairPlay/Widevine/CENC/CBCS, DSP/EQ/Sound Check, Sing Mode (ONNX/CoreML), media controls, Cast/AirPlay/DLNA | `amuseic-app` UI logic |
| `amuseic-lyrics` | Lyrics parsing, sync, romanization, YouLyPlus & yourLyrics Qt renderers | `amuseic-api` or player queue |
| `amuseic-apple-auth` | Apple authentication client/transport/storage & C++ FFI | `amuseic-app` UI |
| `amuseic-auth-helper` | Separate webview executable for Apple sign-in | Main app binary |
| `amuseic-app` | `AMuseic` binary, `cxx-qt` bridge, Qt 6/QML UI, shaders, settings, Discord/Last.fm/Wrapper integrations | Domain business logic |

Put new logic in the crate that owns that domain—never dump API mapping, playback/DRM, queue state, or lyrics parsing into `amuseic-app` or QML.

## 3. Rust & `cxx-qt` Bridge Rules

- **Thin bridge:** `crates/amuseic-app/src/bridge.rs` holds only the `#[cxx_qt::bridge]` declarations. Put implementations in `crates/amuseic-app/src/bridge/` (`app.rs`, `auth.rs`, `lyrics.rs`, `page.rs`, `player.rs`, `router.rs`, `state.rs`) or delegate to the owning crate.
- **Edition & profile:** Workspace uses Rust `edition = "2024"` and `incremental = false` (`CARGO_INCREMENTAL=0`).
- **Error handling & style:** Propagate or log/surface errors explicitly; avoid `.unwrap()` / `.expect()` on runtime, network, file I/O, or playback paths. Match surrounding Rust/C++20/Obj-C++ style.

## 4. QML, Styling, Localization & Build Rules

- **No hardcoded UI strings:** Every user-facing string in QML MUST use `Strings.t(...)` or `Strings.plural(...)` (`crates/amuseic-app/qml/singletons/Strings.qml`) backed by `assets/locales/`. Never hardcode English text in QML or Rust UI code.
- **Use QML singletons** (`crates/amuseic-app/qml/singletons/`):
  - `Theme` (`Theme.qml`) for all colors, theme tokens, radii, and appearance state — never hardcode hex colors or ad-hoc theme constants.
  - `Typography` (`Typography.qml`) for font family, scale, sizes, weights, and line heights.
  - `Router` (`Router.qml`) for navigation.
- **Preserve QML preprocessor directives:** `crates/amuseic-app/build_qml_preprocess.rs` parses `// @style`, `// @style-prop`, `// @slot`, and `// @slot-height` comments at build time for themes and custom slots. Never delete, rename, or break these directives when editing QML.
- **Explicit registration in `crates/amuseic-app/build.rs`:**
  - Any new `.qml` file MUST be added to `QML_FILES`.
  - Any new `.js` file MUST be added to `JS_FILES`.
  - Any new `.vert` / `.frag` shader in `crates/amuseic-app/shaders/` MUST be added to `shader_files`.
  - Files omitted from `build.rs` are excluded from the `.qrc` bundle. Keep `build.rs` content-change checks intact so unchanged `.qsb`/`.qrc`/preprocessed files do not trigger full `cxx-qt-build` rebuilds.
- **Reuse existing components & preserve rendering invariants:**
  - Components: `crates/amuseic-app/qml/components/` (`GlassBackdrop`, `ArtworkImage`, `TrackRow`, `Spinner`, `ContextMenu`, `SvgIcon`, `MarqueeText`, `LockupCard`, etc.).
  - Settings rows: `crates/amuseic-app/qml/overlays/settings/` (`SettingsInsetGroup`, `SettingsSwitchRow`, `SettingsPopupSelectRow`, `SettingsButtonRow`, `SettingsInlineSliderRow`, `SettingsExpandRow`, `SettingsSortableListRow`).
  - Use `GlassBackdrop` (shared Kawase blur pyramid) instead of creating per-overlay blur passes; respect `ArtworkImage` animated-media unload/reload lifecycle; keep `MiniPlayerWindow` and `VideoPlayer` lazy-loaded.

## 5. Testing & Verification

- **Where tests matter most:** Add/update unit tests at critical boundaries where regressions are silent—API response mapping (`amuseic-api`), lyrics parsing/sync (`amuseic-lyrics`), CBCS/CENC/HLS/playback (`amuseic-playback`), queue/preemption/offline cache (`amuseic-musickit`), and routing/i18n/models (`amuseic-core`).
- **Required checks before finishing** (use `.\build.ps1` on Windows PowerShell):

```sh
cargo fmt --all -- --check
cargo clippy --workspace --all-targets -- -D warnings
./build.sh test
./build.sh check   # requires Qt 6; review qmllint output directly (warnings are non-fatal)
```

For targeted runs or full builds:

```sh
cargo test -p amuseic-core -p amuseic-api -p amuseic-lyrics -p amuseic-musickit -p amuseic-playback -p amuseic-app
./build.sh doctor
./build.sh build
```

## 6. Secrets & Artifacts

Never commit or paste Apple account tokens, Media User Tokens, cookies, personal library data, or downloaded/generated Sing Mode ML model files (`.onnx`, `.mlpackage`, etc.).
