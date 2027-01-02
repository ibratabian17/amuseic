# Architecture

AMuseic is organized as a shared Rust workspace powering two native frontends:
a **desktop client** written in Qt 6 / QML (`cxx-qt`) and an **Android & Android TV
client** written in Kotlin / Jetpack Compose (Material 3 Expressive & Compose for
TV) backed by a Rust JNI bridge.

## Workspace map

```mermaid
flowchart TD
    UI["amuseic-app<br/>Qt 6 / QML desktop shell"] --> BR["Rust ↔ QML bridge (cxx-qt)"]
    ANDUI["android/<br/>Kotlin / Jetpack Compose UI"] --> JNI["amuseic-android<br/>Rust JNI bridge"]
    BR --> ENG["amuseic-engine<br/>headless state, settings, services"]
    JNI --> ENG
    ENG --> CORE["amuseic-core<br/>models, routing, i18n"]
    ENG --> API["amuseic-api<br/>Apple Music requests"]
    ENG --> MK["amuseic-musickit<br/>account, controller, queue"]
    ENG --> AAUTH["amuseic-apple-auth<br/>native Apple Account auth"]
    MK --> API
    MK --> PB["amuseic-playback<br/>streaming, decode, DSP"]
    UI --> LY["amuseic-lyrics<br/>parse, sync, YouLy view"]
    ENG --> LY
    MK --> LY
    AUTH["amuseic-auth-helper<br/>desktop authorization webview"] --> MK
    ASSETS["assets / bundle / scripts"] --> UI
    ASSETS --> ANDUI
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

- **`amuseic-app`** owns the Qt 6 desktop entry point, QML pages and overlays,
  the `cxx-qt` bridge, desktop-specific settings (`DesktopSettings`), theme
  management, updater, and platform window/rendering glue.
- **`amuseic-android`** exposes the Rust `amuseic-engine` to Android over JNI,
  compiled into `libamuseic_android.so` for `arm64-v8a`, `armeabi-v7a`, and
  `x86_64`.
- **`android/`** is the Kotlin / Jetpack Compose (Material 3 Expressive)
  Android and Android TV application (`minSdk 26`, `compileSdk 37`,
  `targetSdk 36`). It provides:
  - Touch phone/tablet UI (`MainActivity`) and a dedicated 10-foot **Android TV**
    Leanback UI (`TvMainActivity`, `com.amuseic.app.tv.*`, `androidx.tv.material`)
    with D-pad focus highlights, minimalist sidebar, 2-column search categories,
    media remote key handling, TV Now Playing, TV Music Video player, and
    TV-friendly sign-in.
  - **Dynamic artwork theming** (`ArtworkDynamicPalette.kt`) using Material
    Color Utilities (`QuantizerCelebi`, `Score`, `SchemeTonalSpot` in HCT) to
    derive a Material 3 palette from the currently playing song's artwork,
    alongside Material You wallpaper dynamic color.
  - GPU-accelerated live 3×4 artwork progressive blur/mirror renderer
    (`PortraitLiveVideoBleed`), synced lyrics view (`YouLyLyricsView`),
    foreground media service (`AmuseicPlaybackService`), Android Keystore
    AES-256-GCM credential encryption (`AndroidKeystoreCrypto`), `music.apple.com`
    deep links, Baseline Profile (`baseline-prof.txt` + `androidx.profileinstaller`),
    device-tuned Coil image caches (`AmuseicApplication`), and generated
    resources synced from desktop locales and SVG icons.
- **`amuseic-engine`** is the Qt-free headless application layer shared by
  both desktop and Android: `platform` (`PlatformContext`), `events`
  (`EngineCommand`/`EngineEvent` bus), `settings` (`CoreSettings`), `state`,
  `auth`, `page`, `player`, `library_sync`, `lyrics`, `external_lyrics`,
  `lyrics_translation`, `lyrics_prompts`, `animated_artwork_cache`, and
  cross-platform `integrations` (Last.fm, ListenBrainz, Wrapper).
- **`amuseic-apple-auth`** implements native Apple Account authentication,
  transport, credential storage, and C++ FFI (built via CMake).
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
  Qt lyrics renderers used by the desktop app (alongside frame payloads used on
  Android).
- **`amuseic-auth-helper`** hosts the desktop Apple Music Web authorization
  flow in a separate webview executable.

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

On Android, `PortraitLiveVideoBleed` mirrors the Qt fullscreen progressive blur
architecture in OpenGL ES 3.0 on a single `TextureView`: ExoPlayer decodes 3×4
animated artwork directly into an external OES texture (crossfading smoothly
from the static cover fallback), mirrors the lower reflection strip, builds a
multi-tier Dual Kawase blur pyramid down to `1/128` resolution, and composites
a concave progressive blur and scrim in one GPU pass.

## Build and resources

`crates/amuseic-app/build.rs` invokes Qt's build tooling, compiles shader
resources with `qsb`, packages icons and registers QML files. The desktop entry
point is `crates/amuseic-app/src/main.rs`. On Android, `scripts/sync-android-assets.py`
generates Android string and vector resources from `assets/locales/` and
`assets/icons/`, `cargo-ndk` compiles `crates/amuseic-android` into
`android/app/src/main/jniLibs/`, and Gradle (`android/`) packages the APK.
The root `build.sh` (macOS/Linux + Android) and `build.ps1` (Windows) wrap
Cargo, Qt, and Android toolchain discovery, while `scripts/bundle-macos.sh`,
`scripts/bundle-linux.sh`, and `scripts/bundle-windows.ps1` assemble
distributable desktop bundles.

## Platform boundaries

macOS (`arm64`, `x86_64`), Linux (`x86_64`, `aarch64`), Windows (`x64`,
`arm64`), and Android / Android TV (`arm64-v8a`, `armeabi-v7a`, `x86_64`,
API 26+) are supported targets:

- **macOS** configures native menus and windows, integrates with MediaPlayer /
  Now Playing, and can use CoreML (Apple Neural Engine) or ONNX Runtime for
  Sing Mode.
- **Linux** uses Qt, WebKitGTK (`amuseic-auth-helper`), D-Bus/MPRIS media
  controls, and `scripts/bundle-linux.sh` for `.AppDir` / `.AppImage` / `.deb` /
  `.rpm` / `.flatpak` / `.tar.gz` packaging.
- **Windows** uses Qt, WebView2 (`amuseic-auth-helper`), Windows SMTC media
  controls, DirectML/ONNX Runtime for Sing Mode, and `scripts/bundle-windows.ps1`
  for portable `.zip` packaging.
- **Android & Android TV** uses Kotlin, Jetpack Compose (Material 3 Expressive
  and Compose for TV), Material Color Utilities, Media3 ExoPlayer, OpenGL ES 3.0
  shaders, Android Keystore crypto, Baseline Profiles, and `amuseic-android` JNI
  bindings built with `cargo-ndk` and Gradle (`ort` uses dynamic loading on
  32-bit `armeabi-v7a`).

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
