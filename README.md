# AMuseic

[![License: Apache-2.0](https://img.shields.io/badge/License-Apache--2.0-blue.svg)](LICENSE)
![macOS 13+ arm64 | x86_64](https://img.shields.io/badge/macOS-13%2B%20(arm64%20%7C%20x86__64)-lightgrey)
![Linux x86_64 | aarch64](https://img.shields.io/badge/Linux-x86__64%20%7C%20aarch64-lightgrey)
![Windows x64 | arm64](https://img.shields.io/badge/Windows-x64%20%7C%20arm64-lightgrey)

A native Apple Music desktop client built with Rust and Qt 6, with synchronized lyrics and **Sing Mode**, which reduces vocals in the playing track so you can sing along.

![AMuseic banner](docs/amuseic-image.png)

> **Unofficial:** AMuseic is an independent project, not affiliated with, endorsed by or sponsored by Apple Inc. Apple Music requires an Apple account and, for playback, an active subscription.
>
> **Terms of Service warning:** Using AMuseic may violate Apple's Terms of Service, including the Apple Media Services Terms and Conditions. Your Apple account could be restricted or suspended. You use it at your own risk, and the maintainers accept no responsibility for any consequences.
>
> **Note on Lossless:** Signing in with your Apple Account (the default sign-in method) unlocks native Lossless and Hi-Res Lossless playback, which you can enable in **Settings → Playback**. If you sign in via **Apple Music Web** instead, Lossless playback requires connecting an optional [Apple Music Android Wrapper](https://github.com/SyngUp/wrapper) in **Settings → Integrations**, while **Dolby Atmos** works with both sign-in methods. If you are upgrading from an older AMuseic version, sign out and sign back in to use Apple Account sign-in.

## Features

**Sing Mode & Lyrics**
- Vocal reduction with selectable **HTDemucs** (Studio) and **UVR-MDX-NET** (Fast) models, using an ONNX compute backend (CPU/GPU) or Apple Neural Engine (CoreML) on macOS. Models are downloaded and cached on first setup.
- Word-by-word synchronized lyrics with selectable **YouLyPlus** (Android style) and **yourLyrics** (Apple/iOS style) renderers and dynamic artwork background.
- Optional external lyrics providers with local caching, plus offline romanization and external translation/romanization via Google Translate, Gemini AI, OpenRouter, or DeepL.

**Browse and manage**
- Home, New and Radio pages, charts, **Concerts**, and item details (including multi-disc separators and clickable related artists).
- Catalog and library search, with suggestions and recent searches.
- Library songs, albums, artists, music videos, Made for You, and **Downloaded** tracks for offline playback.
- Playlists (create, folders, collaborative playlists, edit metadata/artwork, reorder, and drag-and-drop tracks onto sidebar playlists), pins, favorites, Suggest Less, radio stations, sharing links and social profiles.

**Playback & Casting**
- Standard transport controls, Up Next queue management, autoplay and history.
- Native **Lossless** and **Hi-Res Lossless** playback via Apple Account sign-in (with built-in device authorization management in Settings → General), **Dolby Atmos** and **Dolby Passthrough (AC-3 / E-AC-3)**, plus ten-band equalizer, Sound Check, gapless playback and crossfade.
- **Cast** to **Google Cast (Chromecast)**, **AirPlay**, and **DLNA / UPnP** speakers and TVs from the player bar.
- Mini-player, fullscreen player, video player, encrypted song caching, and desktop media controls.

**Customization & Integrations**
- **Discord Rich Presence** with customizable status formatting and **Last.fm** scrobbling, plus optional **Apple Music Android Wrapper** integration in Settings → Integrations.
- Light, dark or automatic appearance, accent colors, persistent UI scaling (75%–150%), custom CSS themes, ambient artwork tint, animated artwork caching, and contrast and motion settings.
- 40 bundled interface locales, plus Apple Music storefront and language selection.

See the [feature guides](docs/index.md) for details.

## Installation

### Prebuilt downloads

Prebuilt desktop bundles for **macOS (arm64, x86_64)**, **Linux (x86_64, aarch64)**, and **Windows (x64, arm64)** are published via GitHub Releases:

- **Stable releases** (`v*` tags): `AMuseic-macos-arm64.zip`, `AMuseic-macos-x86_64.zip`, `AMuseic-linux-x86_64.AppImage` / `.deb` / `.rpm` / `.flatpak` / `.tar.gz`, `AMuseic-linux-aarch64.AppImage` / `.deb` / `.rpm` / `.flatpak` / `.tar.gz`, `AMuseic-windows-x64.zip`, `AMuseic-windows-arm64.zip`
- **Nightly prereleases** (`nightly` tag, built from `main`): rolling builds for testing latest changes

### Build from source

**Common requirements**
- Rust and Cargo (2024 edition) via `rustup`
- Qt 6.7+ (**6.12** recommended) with Qt Quick/QML, Qt Multimedia, Qt SVG, and Qt Shader Tools (`qmake` / `qmake6` and `qsb`)
- CMake 3.24+ and a C++20 compiler

**macOS (Apple Silicon & Intel)**
```sh
xcode-select --install
brew install qt cmake
./build.sh doctor
./build.sh build --release
./build.sh bundle --release   # outputs target/AMuseic.app
```
> Building for Intel (`x86_64-apple-darwin`) also requires an ONNX Runtime dylib (`ORT_LIB_LOCATION` + `ORT_PREFER_DYNAMIC_LINK=1`). See [macOS build instructions](docs/installation.md#macos).

**Linux (x86_64 & aarch64)**
```sh
# Ubuntu/Debian example (see docs/installation.md for Fedora, Arch, and Qt 6.12 via aqtinstall)
sudo apt install build-essential cmake clang lld pkg-config \
  libasound2-dev libdbus-1-dev libsecret-1-dev libgtk-3-dev libwebkit2gtk-4.1-dev \
  libgl1-mesa-dev libxkbcommon-dev libvulkan-dev libxcb-cursor0 libxcb-xinerama0 \
  qt6-base-dev qt6-declarative-dev qt6-multimedia-dev qt6-svg-dev qt6-shader-baker 'qml6-module-*'

./build.sh doctor
./build.sh build --release
./build.sh bundle --release   # outputs target/Amuseic.AppDir, .tar.gz, and (.AppImage, .deb, .rpm, .flatpak when tools are installed)
```

**Windows (x64 & arm64 — Developer PowerShell for VS 2022)**
```powershell
# Requires Visual Studio 2022 (Desktop development with C++), Rust (MSVC), Qt 6.7+ MSVC, and WebView2
.\build.ps1 doctor
.\build.ps1 build --release
.\build.ps1 bundle --release  # outputs target\AMuseic-windows\ and target\AMuseic-windows.zip
```

If Qt tools aren't on `PATH`, set `QMAKE=/path/to/qmake6` and `QSB_PATH=/path/to/qsb` (or `$env:QMAKE` / `$env:QSB_PATH` on Windows). See [Installation](docs/installation.md) for full per-platform instructions, `aqtinstall` commands, and bundling details.

## Quick start

1. Run `./build.sh run` (macOS/Linux) or `.\build.ps1 run` (Windows).
2. Click **Sign In** and log in with your Apple Account for library sync and native Lossless playback, or choose **Apple Music Web** / manual Media User Token import. You can sign out, deauthorize, or manage devices anytime in **Settings → General**.
3. Start playback, then open **Lyrics** or **Up Next** from the player controls.
4. For Sing Mode, go to Settings → Playback, enable it, wait for model setup, then lower the vocal level from the lyrics view.

Availability, audio quality and features can vary by account, storefront, device and content.

## Keyboard shortcuts

| Action | Shortcut |
|---|---|
| Play / pause | `Space` |
| Seek back / forward (10 s) | `Left` / `Right` |
| Volume down / up (5%) | `Down` / `Up` |
| Mute | `M` |
| Lyrics | `L` |
| Up Next | `Q` |
| Fullscreen player | `F` |
| Focus search | System Find shortcut |
| Back / forward | `Alt+Left` / `Alt+Right` or `Ctrl+[` / `Ctrl+]` |
| Close topmost panel | `Escape` |

macOS menus add more, including `⌘1`–`⌘5` for Home/New/Radio/Library/Search, `⌘N` for a new playlist, and **File > Export Library…**, which saves your library and playlists as an XML file like the one Apple Music exports.

## FAQ

**Is Sing Mode a karaoke catalog?** No. It processes the current track to reduce vocals and doesn't guarantee complete removal.

**Which platforms are supported?** macOS (arm64, x86_64), Linux (x86_64, aarch64), and Windows (x64, arm64). Build and bundle helpers are provided for macOS/Linux (`build.sh`) and Windows (`build.ps1`).

More help: [FAQ](docs/faq.md) and [troubleshooting](docs/troubleshooting.md).

## Contributing

Contributions are welcome. See [CONTRIBUTING.md](CONTRIBUTING.md) and the [known issues](ISSUES.md) first.

## License

[Apache License 2.0](LICENSE)

## Acknowledgments

Built with Rust, Qt 6/QML and the crates in the Cargo manifests. Sing Mode uses HTDemucs and UVR-MDX-NET models; verify their attribution and redistribution terms before redistributing model files. Apple Music and related marks belong to Apple Inc.
