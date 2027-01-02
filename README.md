# AMuseic

[![License: Apache-2.0](https://img.shields.io/badge/License-Apache--2.0-blue.svg)](LICENSE)
![macOS 13+ arm64 | x86_64](https://img.shields.io/badge/macOS-13%2B%20(arm64%20%7C%20x86__64)-lightgrey)
![Linux x86_64 | aarch64](https://img.shields.io/badge/Linux-x86__64%20%7C%20aarch64-lightgrey)
![Windows x64 | arm64](https://img.shields.io/badge/Windows-x64%20%7C%20arm64-lightgrey)

A native Apple Music client for desktop (Rust + Qt 6) and Android / Android TV (Rust JNI + Jetpack Compose / Material 3 Expressive), with synchronized lyrics and **Sing Mode**, which reduces vocals in the playing track so you can sing along.

![AMuseic banner](docs/amuseic-image.png)

> **Unofficial:** AMuseic is an independent project, not affiliated with, endorsed by or sponsored by Apple Inc. Apple Music requires an Apple account and, for playback, an active subscription.
>
> **Terms of Service warning:** Using AMuseic may violate Apple's Terms of Service, including the Apple Media Services Terms and Conditions. Your Apple account could be restricted or suspended. You use it at your own risk, and the maintainers accept no responsibility for any consequences.
>
> **Note on Lossless:** Signing in with your Apple Account (the default sign-in method) unlocks native Lossless and Hi-Res Lossless playback, which you can enable in **Settings → Playback**. If you sign in via **Apple Music Web** instead, Lossless playback requires connecting an optional [Apple Music Android Wrapper](https://github.com/SyngUp/wrapper) in **Settings → Integrations**, while **Dolby Atmos** works with both sign-in methods. If you are upgrading from an older AMuseic version, sign out and sign back in to use Apple Account sign-in.

## Features

**Sing Mode & Lyrics**
- Real-time vocal reduction (**Sing Mode**) with selectable studio (**HTDemucs**) and fast (**UVR-MDX-NET**) models on macOS, Windows, Linux, and Android.
- Word-by-word synced lyrics with two visual styles (**YouLyPlus** and **yourLyrics**) and dynamic artwork backgrounds.
- Offline pronunciation guides (romanization), lyrics translation via Google Translate, Gemini AI, OpenRouter, or DeepL, and optional external lyrics sources.

**Library, Uploads & Editing**
- Full library browsing (Songs, Albums, Artists, Music Videos, Made for You, and **Downloaded** tracks for offline playback) with fast synced search across both your library and the Apple Music catalog.
- **Upload your own songs** to iCloud Music Library by dropping files or folders onto Songs or Recently Added (or choosing **Upload Songs…**). MP3 and AAC files upload directly, while lossless and other formats (FLAC, ALAC, WAV, AIFF, OGG, Opus) are automatically converted to high-quality AAC while keeping your tags and cover art. On Android, pick MP3 and AAC files with **Upload Songs…** in the three-dot menu on the Songs page.
- **Edit Song Info** directly in your cloud library—change titles, artists, albums, cover art, and other tags for single tracks, multi-selections, or whole albums (plus a `tags` command for batch terminal edits)—and **Export Library** to an Apple Music-compatible XML file.
- **Playlists & Collaboration**: create and organize playlist folders, upload custom playlist cover art, reorder songs, add from suggested tracks, drag songs onto sidebar playlists, and host or join **collaborative playlists** with invite links, member approval, and emoji reactions on songs.
- **Music Pins**: pin favorite songs, albums, playlists, or artists to your library, move pins to the top, and choose whether clicking a pin plays or shuffles.

**Discovery & Social**
- Home, New, Radio, Charts, and **Concerts**—filter upcoming shows by location, date, or genre, check ticket links, and add concerts straight to your calendar.
- Full **Apple Music Social Profiles**: edit your name, handle, avatar, privacy, and shared playlists; search for friends, manage follow requests, see what friends are listening to, and manage artist/friend notifications.
- Playback updates your Apple Music listening history so **Replay**, Recently Played, and recommendations stay in sync.
- Favorites, Suggest Less, personal radio stations, and shareable links.

**Playback & Casting**
- Native **Lossless** and **Hi-Res Lossless** playback via Apple Account sign-in (with built-in device management in Settings → General), plus **Dolby Atmos** and surround-sound passthrough to compatible receivers.
- 10-band equalizer, Sound Check (consistent volume between tracks), gapless playback, crossfade, Up Next queue management, and autoplay.
- **Cast** to **AirPlay**, **Google Cast (Chromecast)**, and **DLNA / UPnP** speakers and TVs (with optional TV lyrics/visuals), plus **Continue on iPhone** to hand off your current song, playback position, and queue straight to Apple Music on iPhone via Shortcuts.
- Mini-player, fullscreen player, music video player with subtitles (with TV badges on video items in track lists), encrypted song caching, background song-change notifications, and desktop/Android media controls.

**Android & Android TV**
- Native Kotlin / Jetpack Compose client (**Material 3 Expressive**) for Android 8.0+ phones, tablets, and **Android TV** (`TvMainActivity` with Leanback launcher, minimalist sidebar, D-pad navigation, media remote keys, TV Now Playing, and TV music video playback).
- **Dynamic Color from Now Playing** powered by Material Color Utilities (generating a Material 3 palette from the playing song's artwork) alongside **Material You** wallpaper color.

**Customization & Integrations**
- **Discord Rich Presence** (desktop) with customizable status formatting, **Last.fm** and **ListenBrainz** scrobbling, and optional **Apple Music Android Wrapper** support in Settings → Integrations.
- Light, dark, or automatic appearance, accent colors, UI scaling (75%–150%, desktop), custom CSS themes (desktop), dynamic artwork/Material You theming (Android), ambient artwork tint, animated artwork, and accessibility options for contrast and reduced motion.
- 40 interface languages, plus Apple Music storefront and language switching.

See the [feature guides](docs/index.md) for details.

## Installation

### Prebuilt downloads

Prebuilt bundles for **macOS (arm64, x86_64)**, **Linux (x86_64, aarch64)**, **Windows (x64, arm64)**, and **Android / Android TV (arm64-v8a, armeabi-v7a, x86_64)** are published via GitHub Releases:

- **Stable releases** (`v*` tags): `AMuseic-macos-arm64.zip`, `AMuseic-macos-x86_64.zip`, `AMuseic-linux-x86_64.AppImage` / `.deb` / `.rpm` / `.flatpak` / `.tar.gz`, `AMuseic-linux-aarch64.AppImage` / `.deb` / `.rpm` / `.flatpak` / `.tar.gz`, `AMuseic-windows-x64.zip`, `AMuseic-windows-arm64.zip`, `AMuseic-android-arm64-v8a.apk`, `AMuseic-android-armeabi-v7a.apk`, `AMuseic-android-x86_64.apk`
- **Nightly prereleases** (`nightly` tag, built from `main`): rolling desktop and Android builds for testing latest changes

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
# Requires Visual Studio 2022 (Desktop development with C++), CMake 3.24+, Rust (MSVC), Qt 6.7+ MSVC, and WebView2
.\build.ps1 doctor
.\build.ps1 build --release
.\build.ps1 bundle --release  # outputs target\AMuseic-windows\ and target\AMuseic-windows.zip
```

**Android & Android TV (arm64-v8a, armeabi-v7a & x86_64 — Android 8.0 / API 26+)**
```sh
# Requires Android SDK (ANDROID_HOME), Android NDK, JDK 17+ (or Android Studio JBR), Python 3, and cargo-ndk
rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android
cargo install cargo-ndk

./build.sh doctor
./build.sh android              # builds Rust JNI libs, syncs assets, and outputs debug APK
./build.sh android --benchmark  # release Rust + R8 minified APK signed with debug key
./build.sh android --release    # release APK (requires AMUSEIC_KEYSTORE_* env vars)

# Install & launch on a connected device/emulator (supports phone, tablet, and tv layouts via scrcpy)
./build.sh run --target=android --benchmark --layout=tv
```

If Qt tools aren't on `PATH`, set `QMAKE=/path/to/qmake6` and `QSB_PATH=/path/to/qsb` (or `$env:QMAKE` / `$env:QSB_PATH` on Windows). See [Installation](docs/installation.md) for full per-platform instructions, `aqtinstall` commands, Android signing/incremental commands, and bundling details.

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
| Select all songs in the list | `Ctrl+A` / `⌘A` |
| Edit info of the selected songs | `Ctrl+I` / `⌘I` |
| Back / forward | `Alt+Left` / `Alt+Right` or `Ctrl+[` / `Ctrl+]` |
| Close topmost panel | `Escape` |

macOS menus add more, including `⌘1`–`⌘5` for Home/New/Radio/Library/Search, `⌘N` for a new playlist, and **File > Export Library…**, which saves your library and playlists as an XML file like the one Apple Music exports.

## FAQ

**Is Sing Mode a karaoke catalog?** No. It processes the current track to reduce vocals and doesn't guarantee complete removal.

**Which platforms are supported?** Desktop: macOS (`arm64`, `x86_64`), Linux (`x86_64`, `aarch64`), and Windows (`x64`, `arm64`). Mobile & TV: Android 8.0+ phones, tablets, and Android TV (`arm64-v8a`, `armeabi-v7a`, `x86_64`), with prebuilt APKs on GitHub Releases and source builds via `./build.sh android`. Build and bundle helpers are provided for macOS/Linux (`build.sh`) and Windows (`build.ps1`).

More help: [FAQ](docs/faq.md) and [troubleshooting](docs/troubleshooting.md).

## Contributing

Contributions are welcome. See [CONTRIBUTING.md](CONTRIBUTING.md) and the [known issues](ISSUES.md) first.

## License

[Apache License 2.0](LICENSE)

## Acknowledgments

Built with Rust, Qt 6/QML and the crates in the Cargo manifests. Sing Mode uses HTDemucs and UVR-MDX-NET models; verify their attribution and redistribution terms before redistributing model files. Apple Music and related marks belong to Apple Inc.
