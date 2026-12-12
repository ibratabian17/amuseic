---
name: amuseic-deslop
description: "Code comment hygiene for AMuseic (Rust 2024, QML/JS, C++20/Obj-C++): remove generic AI-slop comments, preserve valuable notes and build-time QML/theme directives, never touch code."
allowed-tools: Read, Write, Edit, Glob, Grep
---
# amuseic-deslop

> Anti Slop: Rules for AI Coding Agents, adapted for **AMuseic** (8-crate Rust 2024 workspace + Qt 6 / QML / C++20 / Obj-C++ desktop client).

> This skill filters comments that read as generically AI (decorative banners, step-by-step narration, restating the obvious, stiff/loud phrasing) across Rust, QML, JS, C++, and Obj-C++ while preserving comments that carry real engineering context and build-time directives.

## How to use this skill

- Load whenever writing, reviewing, or cleaning up comments in AMuseic.
- Every entry has the same shape: **Tell** (the pattern), **Why** (why it reads as slop), **Fix** (what to do instead).
- **Scope guardrail:** this skill only modifies comments. Never modify executable code, QML bindings, identifiers, imports, formatting, indentation, control flow, or logic. Preserve existing unrelated comments and docstrings.
- **AMuseic directive guardrail:** never remove, rename, or reformat build-time QML preprocessor directives or theme CSS metadata comments (see *AMuseic Directives — Never Strip*).

## AMuseic Directives — Never Strip

These look like comments to a naive pass, but they are parsed at build time or runtime:

- **QML preprocessor directives** in `crates/amuseic-app/qml/` (parsed by `crates/amuseic-app/build_qml_preprocess.rs`):
  - `// @style ...`
  - `// @style-prop ...`
  - `// @slot ...`
  - `// @slot-height ...`
- **Theme CSS header metadata** in `theme.css` (parsed by `crates/amuseic-app/src/theme_manager.rs`):
  - `/* @name ... @author ... @version ... @description ... @disable ... */`
- **`cxx-qt` / FFI / shader annotations**:
  - Any comment required by `cxx-qt-build`, C++/Obj-C++ bridge headers, or Qt `.qrc`/shader tooling.

## Comments That Add Nothing

### Decorative Separators

- **Tell:** banner comments built from repeated characters, ALL CAPS labels, or box drawing around a section name: `// =======================` around `Playback`, `// -------- QUEUE --------`, or `/* ---- ROUTES ---- */` in Rust, QML, JS, or C++.
- **Why:** the decoration is the message. Wrapping labels in `=` or `-` signals generated boilerplate without adding information, and ALL CAPS reads as shouting.
- **Fix:** replace with a single plain sentence-case line, or remove entirely if the section is already obvious from the surrounding code or crate structure.

### Restating the Obvious

- **Tell:** a comment that repeats what the next line or declaration already shows, like `// Initialize player state` above `let state = PlayerState::new()`, `// Play button` above a `playBtn` `Item`, `// Track title` above `text: track.title`, or `// Return result` above `Ok(res)`.
- **Why:** it doubles the reading load without adding anything. The code or QML `id` already says it.
- **Fix:** remove and leave the line of code alone.

### Workflow Narration

- **Tell:** comments that narrate flow step by step, like `// Step 1: Fetch manifest`, `// Step 2: Decrypt segment`, `// Step 3: Push to ring buffer`, or `// First...`, `// Next...`, `// Finally...`.
- **Why:** control flow is already visible in the code. Numbering it reads like a checklist, not an explanation.
- **Fix:** remove. If a function is genuinely hard to follow, split it into small well-named helpers rather than narrating it.

### Empty Labels

- **Tell:** generic labels with no fact behind them: `// Main logic`, `// Core logic`, `// Helper function`, `// Error handling`, `// UI layout`, or `// Note: This is important.`
- **Why:** the label names a category, not a fact.
- **Fix:** remove unless it states a concrete constraint (e.g., `// Retries happen only on 5xx` or `// Must run on the Qt main thread` earns its place; `// Main logic` does not).

### Vague Placeholders

- **Tell:** comments that promise future work without saying what: `// TODO: Improve this`, `// Future improvements`, `// Handle edge cases later`.
- **Why:** a vague TODO is noise. It names a feeling instead of an actionable task.
- **Fix:** remove. Keep a TODO only when it names a specific task and the reason/context to act on it.

### Signature Echo

- **Tell:** docstrings (`///` in Rust, `/** */` in JS/C++) that only restate the function name and parameters, like `/// Gets the track by ID. @param id The track ID.` on `pub fn get_track(id: &str)`.
- **Why:** echoing the signature adds length without explaining behavior.
- **Fix:** keep concise docstrings on new public functions/types that explain intent, invariants, error conditions, or side effects; drop parameter-by-parameter echoes.

### Decorative Emoji

- **Tell:** emoji used as decoration in comments (`// ✅ Done`, `// 🚀 Fast path`, `// 🔒 Thread-safe`).
- **Why:** visual noise in source files.
- **Fix:** replace with plain text only if the fact matters, otherwise remove.

### End Markers

- **Tell:** comments marking closing braces (`} // end if`, `} // end for`, `// End PlayerBar`).
- **Why:** the closing brace already ends the block.
- **Fix:** remove.

## How It Should Read

### The Over-Explained Comment

- **Tell:** a multi-line paragraph stacking history, issue numbers, and "because X, so Y, therefore Z" chains around a one-line constraint.
- **Why:** padding buries the actual invariant under prose.
- **Fix:** cut to the constraint alone: one line, two at most. Keep the platform trap, silent failure, protocol rule, or Qt lifecycle quirk; drop the history essay.

### Line-by-Line Narration

- **Tell:** a comment on every trivial statement in a Rust function, QML handler, or JS helper.
- **Why:** when every line is commented, none of the comments stand out.
- **Fix:** write at most one concise comment per non-obvious logical block, and none when the block is self-explanatory.

### Stiff or Loud Wording

- **Tell:** overly formal or ALL CAPS comments: `// This method is responsible for synchronizing the playback position with the UI bridge` or `// CRITICAL SECTION`.
- **Why:** reads like generated prose instead of a concise engineering note.
- **Fix:** write short, sentence-case lines: `// Sync playback position to the UI bridge.`

## Not a Ban (preserve these in AMuseic)

Never remove comments that explain:

- **QML / Qt lifecycle & rendering invariants**: `Loader` lazy-loading (`MiniPlayerWindow`, `VideoPlayer`), `ArtworkImage` animated-media unload/reload, `GlassBackdrop` shared Kawase blur pyramid, sibling `Component.onCompleted` ordering, `z`-order layering, or `Layout` vs `anchors` constraints.
- **OS & platform traps** (`#[cfg(target_os = ...)]`): macOS AppKit / CoreAudio / CoreML, Linux Wayland/X11 CSD, Windows WASAPI / frameless window quirks.
- **Playback, DRM & streaming invariants**: FairPlay / Widevine / CENC / CBCS, native HLS segment preemption, Sing Mode ONNX/CoreML buffer alignment, audio DSP/EQ/Sound Check state.
- **API & auth contracts**: Apple Music endpoint quirks, storefront/locale rules, `amuseic-apple-auth` transport/storage invariants, rate limits, retry behavior.
- **Concurrency, security & legal notices**: lock ordering, atomics, thread-affinity (`cxx-qt` main-thread requirements), licensing/attribution headers.

Examples that must stay:

```qml
// Both AppBridge and PlayerBridge call loadFromBridge on completion,
// since QML runs sibling onCompleted handlers in no fixed order.
```

```rust
// Skip visible injection on MouseArea for input-forwarding slots (Switch/Slider/ProgressSlider)
// so pressed/hovered bindings keep receiving pointer events.
```

## AMuseic Deslop Checklist

Run these before finishing any comment pass. All answers must be **yes**:

- [ ] Are all `// @style`, `// @style-prop`, `// @slot`, `// @slot-height`, and `theme.css` metadata headers intact?
- [ ] Does every remaining comment explain *why* (an invariant, platform trap, Qt quirk, or contract) rather than *what*?
- [ ] Are decorative separators, ALL CAPS banners, emojis, and end markers removed?
- [ ] Are obvious restatements, step-by-step narrations, empty labels, and vague TODOs removed?
- [ ] Is every comment one line, or two only when the second carries a distinct fact?
- [ ] Is the scope guardrail held: only comments changed, all code/bindings/directives untouched?
