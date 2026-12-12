# Architecture

AMuseic is organized as a Rust workspace. The desktop interface is written in
Qt Quick/QML and communicates with Rust through `cxx-qt`.

## Workspace map

```mermaid
flowchart TD
    UI["amuseic-app<br/>Qt 6 / QML interface"] --> BR["Rust ↔ QML bridge"]
    BR --> CORE["amuseic-core<br/>models, routing, i18n"]
    BR --> API["amuseic-api<br/>Apple Music requests"]
    BR --> MK["amuseic-musickit<br/>account, controller, queue"]
    MK --> API
    MK --> PB["amuseic-playback<br/>streaming, decode, DSP"]
    UI --> LY["amuseic-lyrics<br/>parse, sync, YouLy view"]
    MK --> LY
    AUTH["amuseic-auth-helper<br/>authorization webview"] --> MK
    ASSETS["assets / bundle / scripts"] --> UI
```

## Main runtime flow

```mermaid
sequenceDiagram
    actor Listener
    participant UI as Qt/QML app
    participant Bridge as Rust bridge
    participant Account as MusicKit session
    participant API as Apple Music API
    participant Playback as Playback backend

    Listener->>UI: Sign in or browse
    UI->>Bridge: Invoke an app action
    Bridge->>Account: Read authorization/session state
    Bridge->>API: Load catalog, library or search data
    API-->>Bridge: Return decoded resources
    Bridge-->>UI: Update QML properties and models
    Listener->>UI: Start playback
    UI->>Bridge: Play selected item
    Bridge->>Account: Resolve authorized media
    Account->>Playback: Load stream and metadata
    Playback-->>UI: Playback events and position
```

## Components

- **`amuseic-app`** owns the application entry point, QML pages and overlays,
  shared state bridges, settings access, animated artwork caching, external
  lyrics translation/romanization, and platform/service integrations (Discord
  Rich Presence, Last.fm, Apple Music Android Wrapper).
- **`amuseic-core`** contains common models, route handling, artwork helpers and
  localization (40 bundled locales in `assets/locales/`).
- **`amuseic-api`** provides the HTTP client, endpoint operations and response
  models used by browsing, search, library, concerts, playlist editing and
  account actions.
- **`amuseic-musickit`** coordinates account credentials, storefront,
  playback, queue state, item resolution, encrypted song caching and offline
  downloads.
- **`amuseic-playback`** handles native HLS playback, decoding, media controls,
  audio effects, Dolby passthrough (AC-3 / E-AC-3 IEC 61937), video support,
  and LAN casting (Google Cast, AirPlay, DLNA / UPnP). Platform-specific code
  includes macOS integration and optional hardware acceleration paths.
- **`amuseic-lyrics`** parses and synchronizes timed lyrics, applies optional
  offline romanization and provides both the **YouLyPlus** and **yourLyrics**
  Qt lyrics renderers used by the app.
- **`amuseic-auth-helper`** hosts the Apple authorization flow in a separate
  webview executable.

## Rendering and media pipeline

The Qt Quick / RHI UI layer uses several native C++ and Rust optimizations to
keep idle CPU/GPU usage and memory overhead low:

- **Shared glass backdrop pyramid**: Translucent chrome (`GlassBackdrop`)
  samples a single shared `ShaderEffectSource` backed by a cached Kawase blur
  pyramid (`SharedKawasePyramid` in `DualKawaseRhiBackdrop`) rather than
  re-rendering independent blur passes per overlay.
- **Native rounded artwork & animated artwork lifecycle**: Static covers are
  rendered by the C++ `RoundedArtworkItem` with `QNetworkAccessManager`
  caching. Animated artwork (`ArtworkImage.qml`) is proxied through a local
  Rust HTTP cache (`animated_artwork_cache`, served from a 1 GB disk cache
  with 7-day TTL), and off-screen or hidden-page `MediaPlayer` instances are
  unloaded after a short grace period with staggered reloads so scrolling does
  not trigger CPU spikes or redundant network fetches.
- **Lazy secondary windows**: `MiniPlayerWindow` and `VideoPlayer` are created
  on demand rather than held resident in the scene graph at startup.
- **Delta-updated lyrics**: `YouLyLyricsView` culls off-screen lyric lines and
  receives delta frame/word updates from the Rust `YouLyFrameEngine`.

## Build and resources

`crates/amuseic-app/build.rs` invokes Qt's build tooling, compiles shader
resources with `qsb`, packages icons and registers QML files. The app entry
point is `crates/amuseic-app/src/main.rs`. The root `build.sh` (macOS/Linux)
and `build.ps1` (Windows) wrap Cargo and Qt discovery, while
`scripts/bundle-macos.sh`, `scripts/bundle-linux.sh`, and
`scripts/bundle-windows.ps1` assemble distributable platform bundles.

## Platform boundaries

macOS (`arm64`, `x86_64`), Linux (`x86_64`, `aarch64`), and Windows (`x64`,
`arm64`) are all supported desktop targets:

- **macOS** configures native menus and windows, integrates with MediaPlayer /
  Now Playing, and can use CoreML (Apple Neural Engine) or ONNX Runtime for
  Sing Mode.
- **Linux** uses Qt, WebKitGTK (`amuseic-auth-helper`), D-Bus/MPRIS media
  controls, and `scripts/bundle-linux.sh` for `.AppDir` / `.AppImage` /
  `.tar.gz` packaging.
- **Windows** uses Qt, WebView2 (`amuseic-auth-helper`), Windows SMTC media
  controls, DirectML/ONNX Runtime for Sing Mode, and `scripts/bundle-windows.ps1`
  for portable `.zip` packaging.

## Data and external services

The app contacts Apple Music services for account, catalog, library and
playback resources. When enabled, external lyrics lookup, translation and
romanization contact their configured providers (such as Google Translate,
Gemini AI, OpenRouter or DeepL). Optional integrations can connect to Discord
Rich Presence, Last.fm and an Apple Music Android Wrapper service for lossless
keys. Sing Mode obtains its model from the configured download endpoint and
stores it in the application cache. Local network discovery (mDNS/SSDP) is used
when scanning for Cast, AirPlay and DLNA devices. See
[Configuration](configuration.md) for local settings and credential locations.
