# Installation

## Prebuilt downloads

Prebuilt bundles are published on the repository's **GitHub Releases** page for:

- **macOS (arm64)**: `AMuseic-macos-arm64.zip`
- **macOS (Intel x86_64)**: `AMuseic-macos-x86_64.zip`
- **Linux (x86_64)**: `AMuseic-linux-x86_64.AppImage`, `AMuseic-linux-x86_64.deb`, `AMuseic-linux-x86_64.rpm`, `AMuseic-linux-x86_64.flatpak`, `AMuseic-linux-x86_64.tar.gz`
- **Linux (arm64 / aarch64)**: `AMuseic-linux-aarch64.AppImage`, `AMuseic-linux-aarch64.deb`, `AMuseic-linux-aarch64.rpm`, `AMuseic-linux-aarch64.flatpak`, `AMuseic-linux-aarch64.tar.gz`
- **Windows (x64)**: `AMuseic-windows-x64.zip`
- **Windows (arm64)**: `AMuseic-windows-arm64.zip`
- **Android & Android TV**: `AMuseic-android-arm64-v8a.apk`, `AMuseic-android-armeabi-v7a.apk`, `AMuseic-android-x86_64.apk`

Tagged releases (`v*`) are published when the workspace version increases, and a rolling `nightly` prerelease is updated from `main`. A nightly can come out without a macOS build when GitHub has no macOS runner free; the next one that builds brings it back. Only download binaries from the official repository releases.

## Build from source

Build and bundling helpers are provided for macOS and Linux (`./build.sh`) and Windows (`.\build.ps1`).

### Common requirements

- **Rust & Cargo** with Rust 2024 edition support (`rustup`).
- **CMake 3.24+** and a **C++20** compiler (Xcode Command Line Tools on macOS, Clang or GCC on Linux, MSVC / Visual Studio Build Tools on Windows).
- **Desktop only — Qt 6.7 or later** (**Qt 6.12** recommended; CI builds against Qt 6.12.0) with:
  - Qt Quick / QML
  - Qt Multimedia
  - Qt SVG
  - Qt Shader Tools (`qsb`)
- **Desktop only** — Qt 6 `qmake` (`qmake6` on many systems), `qsb`, and platform WebView runtime/headers for `amuseic-auth-helper`:
  - **macOS**: built-in `WKWebView`.
  - **Windows**: Microsoft Edge WebView2 Runtime (pre-installed on Windows 11 and updated Windows 10).
  - **Linux**: `webkit2gtk-4.1` development headers (`libwebkit2gtk-4.1-dev` / `webkit2gtk4.1-devel` / `webkit2gtk-4.1`).

---

### macOS

Supports macOS 13+ on **Apple Silicon (`arm64`)** and **Intel (`x86_64`)**.

1. **Install prerequisites:**
   ```sh
   xcode-select --install
   brew install qt cmake
   ```
   Alternatively, install Qt 6.12 via the Qt Online Installer or `aqtinstall`:
   ```sh
   python3 -m pip install aqtinstall
   python3 -m aqt install-qt mac desktop 6.12.0 clang_64 -m qtmultimedia qtshadertools
   ```
2. **Verify tools and build:**
   ```sh
   ./build.sh doctor
   ./build.sh build --release
   ```
   If Qt is installed outside Homebrew's default prefix, set `QMAKE` and `QSB_PATH`:
   ```sh
   QMAKE=/path/to/Qt/6.12.0/macos/bin/qmake QSB_PATH=/path/to/Qt/6.12.0/macos/bin/qsb ./build.sh build --release
   ```
3. **Intel (`x86_64-apple-darwin`) note:**
   Building natively on Intel macOS or cross-compiling from Apple Silicon (`CARGO_BUILD_TARGET=x86_64-apple-darwin`) requires an ONNX Runtime `1.23.2` macOS `x86_64` dylib for Sing Mode:
   ```sh
   export ORT_LIB_LOCATION=/path/to/onnxruntime-osx-x86_64-1.23.2/lib
   export ORT_PREFER_DYNAMIC_LINK=1
   ```
   `scripts/bundle-macos.sh` automatically copies `libonnxruntime*.dylib` into the `.app` bundle and rewrites `@rpath` before running `macdeployqt`.
4. **Run or bundle:**
   ```sh
   ./build.sh run
   ./build.sh bundle --release
   ```
   Bundling assembles `target/AMuseic.app` (containing both `Contents/MacOS/AMuseic` and `Contents/MacOS/amuseic-auth-helper`). Launch it with:
   ```sh
   open target/AMuseic.app
   ```

---

### Linux

Supports **x86_64** and **aarch64 (arm64)**.

1. **Install system libraries and Qt 6:**

   **Ubuntu / Debian:**
   ```sh
   sudo apt update
   sudo apt install -y \
     build-essential cmake clang lld pkg-config \
     libasound2-dev libdbus-1-dev libsecret-1-dev \
     libgtk-3-dev libwebkit2gtk-4.1-dev \
     libgl1-mesa-dev libxkbcommon-dev libvulkan-dev \
     libxcb-cursor0 libxcb-xinerama0 \
     qt6-base-dev qt6-declarative-dev qt6-multimedia-dev \
     qt6-svg-dev qt6-shader-baker 'qml6-module-*'
   ```

   **Fedora:**
   ```sh
   sudo dnf install -y \
     gcc-c++ cmake clang lld pkgconf-pkg-config \
     alsa-lib-devel dbus-devel libsecret-devel \
     gtk3-devel webkit2gtk4.1-devel \
     mesa-libGL-devel libxkbcommon-devel vulkan-loader-devel \
     qt6-qtbase-devel qt6-qtdeclarative-devel qt6-qtmultimedia-devel \
     qt6-qtsvg-devel qt6-qtshadertools-devel
   ```

   **Arch Linux:**
   ```sh
   sudo pacman -S --needed \
     base-devel cmake clang lld pkgconf \
     alsa-lib dbus libsecret gtk3 webkit2gtk-4.1 \
     mesa libxkbcommon vulkan-icd-loader \
     qt6-base qt6-declarative qt6-multimedia qt6-svg qt6-shadertools
   ```

   **Installing Qt 6.12 with `aqtinstall` (recommended on Ubuntu 22.04/24.04 or older distros):**
   If your distribution ships Qt older than 6.7 (or you want to match CI's Qt 6.12.0), install the non-Qt system libraries above, then install Qt via `aqtinstall`:
   ```sh
   # x86_64
   python3 -m pip install aqtinstall
   python3 -m aqt install-qt linux desktop 6.12.0 linux_gcc_64 -m qtmultimedia qtshadertools -O "$HOME/Qt"
   export QT_DIR="$HOME/Qt/6.12.0/gcc_64"

   # aarch64 (arm64)
   # python3 -m aqt install-qt linux_arm64 desktop 6.12.0 linux_gcc_arm64 -m qtmultimedia qtshadertools -O "$HOME/Qt"
   # export QT_DIR="$HOME/Qt/6.12.0/gcc_arm64"

   export QMAKE="$QT_DIR/bin/qmake"
   export QSB_PATH="$QT_DIR/bin/qsb"
   export QT_PLUGIN_PATH="$QT_DIR/plugins"
   export QML2_IMPORT_PATH="$QT_DIR/qml"
   export LD_LIBRARY_PATH="$QT_DIR/lib:${LD_LIBRARY_PATH:-}"
   ```
   CI compiles C++ shims with Clang on Linux (`export CC=clang CXX=clang++`).

2. **Verify tools, build, and run:**
   ```sh
   ./build.sh doctor
   ./build.sh build --release
   ./build.sh run
   ```

3. **Create a distributable bundle (`AppDir`, `.AppImage`, `.tar.gz`, `.deb`, `.rpm`, `.flatpak`):**
   ```sh
   ./build.sh bundle --release
   ```
   Assembles `target/Amuseic.AppDir` containing `usr/bin/AMuseic`, `usr/bin/amuseic-auth-helper`, the desktop entry, icon, and `AppRun`, and creates `target/AMuseic-linux-<arch>.tar.gz`. When `linuxdeploy` (with `linuxdeploy-plugin-qt`) or `appimagetool` is installed, it populates Qt runtime libraries into `AppDir` and produces `target/AMuseic-linux-<arch>.AppImage`. When `nfpm` is installed, it builds `target/AMuseic-linux-<arch>.deb` and `target/AMuseic-linux-<arch>.rpm` from `bundle/linux/nfpm.yaml`. When `flatpak` and `flatpak-builder` are installed (with `org.gnome.Platform//48` and `org.gnome.Sdk//48`), it builds `target/AMuseic-linux-<arch>.flatpak` from `bundle/linux/com.amuseic.app.yml`.

---

### Windows

Supports **x64** and **arm64**.

1. **Install prerequisites:**
   - **Visual Studio 2022** (or Build Tools for Visual Studio 2022) with the **Desktop development with C++** workload (and the ARM64 C++ build tools if targeting `arm64`).
   - **Rust** (`rustup`, MSVC toolchain).
   - **Qt 6.7+** (**6.12** recommended) with the `msvc2022_64` (or `msvc2022_arm64`) kit plus **Qt Multimedia**, **Qt SVG**, and **Qt Shader Tools**, via the Qt Online Installer or `aqtinstall`:
     ```powershell
     # x64
     python -m pip install aqtinstall
     python -m aqt install-qt windows desktop 6.12.0 win64_msvc2022_64 -m qtmultimedia qtshadertools -O C:\Qt

     # arm64
     # python -m aqt install-qt windows_arm64 desktop 6.12.0 win64_msvc2022_arm64 -m qtmultimedia qtshadertools -O C:\Qt
     ```
   - **Microsoft Edge WebView2 Runtime** (pre-installed on Windows 11 and updated Windows 10).

2. **Open Developer PowerShell for VS 2022** (so `cl.exe`, `link.exe`, and `rc.exe` are on `PATH`), point to Qt if not auto-detected, and build:
   ```powershell
   $env:QT_DIR   = "C:\Qt\6.12.0\msvc2022_64"
   $env:QMAKE    = "$env:QT_DIR\bin\qmake.exe"
   $env:QSB_PATH = "$env:QT_DIR\bin\qsb.exe"

   .\build.ps1 doctor
   .\build.ps1 build --release
   ```

3. **Run or create a portable bundle:**
   ```powershell
   .\build.ps1 run
   .\build.ps1 bundle --release
   ```
   `bundle` assembles `target\AMuseic-windows\` with `AMuseic.exe`, `amuseic-auth-helper.exe`, Qt 6 runtime DLLs/QML modules via `windeployqt.exe`, and companion ONNX Runtime / DirectML / WebView2Loader DLLs when present, plus a portable archive at `target\AMuseic-windows.zip`.

---

### Android & Android TV

Supports **Android 8.0+ (`minSdk 26`)** phones, tablets, and **Android TV** on **`arm64-v8a`**, **`armeabi-v7a`**, and **`x86_64`** (built with Jetpack Compose, Material 3 Expressive, `androidx.tv.material`, and Rust JNI via `amuseic-android`). Qt 6 is **not** required for Android-only builds.

1. **Install prerequisites:**
   - **Android SDK** (`compileSdk 37`, `targetSdk 36`) and **Android NDK** (via Android Studio SDK Manager or `sdkmanager`). `build.sh` auto-discovers `~/Library/Android/sdk` on macOS and `~/Android/Sdk` on Linux, or set `ANDROID_HOME` / `ANDROID_NDK_HOME`.
   - **JDK 17+** (on macOS, `build.sh` automatically falls back to Android Studio's bundled JBR if `JAVA_HOME` is unset).
   - **Python 3** (used by `scripts/sync-android-assets.py` to sync desktop locales and SVG icons into Android generated resources).
   - **Rust Android targets & `cargo-ndk`:**
     ```sh
     rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android
     cargo install cargo-ndk
     ```
   - **Optional for live device testing:** `adb` (Android `platform-tools`) and `scrcpy` 3.0+ (`brew install scrcpy` on macOS) for virtual-display testing across phone, tablet, and TV layouts.

2. **Verify prerequisites and build an APK:**
   ```sh
   ./build.sh doctor

   # Debug build (Rust JNI + asset sync + assembleDebug)
   ./build.sh android
   # -> android/app/build/outputs/apk/debug/app-debug.apk

   # Benchmark build (release Rust + R8 minification, signed with debug key for local device testing)
   ./build.sh android --benchmark
   # -> android/app/build/outputs/apk/benchmark/app-benchmark.apk
   ```
   By default all three ABIs (`arm64-v8a,armeabi-v7a,x86_64`) are compiled. Limit local builds to a single ABI with `AMUSEIC_ANDROID_ABIS=arm64-v8a ./build.sh android --benchmark`. Optional `AMUSEIC_VERSION_NAME` and `AMUSEIC_VERSION_CODE` override the APK version metadata.

3. **Release-signed APK:**
   Release builds require signing credentials via environment variables (or Gradle properties):
   ```sh
   export AMUSEIC_KEYSTORE_PATH=/path/to/release.keystore
   export AMUSEIC_KEYSTORE_PASSWORD=...
   export AMUSEIC_KEY_ALIAS=...
   export AMUSEIC_KEY_PASSWORD=...
   ./build.sh android --release
   # -> android/app/build/outputs/apk/release/app-release.apk
   ```

4. **Install and run on a device or emulator (`./build.sh run --target=android`):**
   `./build.sh run --target=android` detects the connected device's ABI automatically (when `AMUSEIC_ANDROID_ABIS` is unset), builds and installs the APK, and launches it on a `scrcpy` virtual display (or directly via `adb` if `scrcpy` is not installed):
   ```sh
   ./build.sh run --target=android --benchmark                                # phone layout (1080x2400/420)
   ./build.sh run --target=android --benchmark --layout=tablet                # tablet layout (2560x1600/320)
   ./build.sh run --target=android --benchmark --layout=tv                    # Android TV layout (1920x1080/320, launches TvMainActivity)
   ./build.sh run --target=android --benchmark --layout=tablet --size=2560x1600 --dpi=320
   ./build.sh run --target=android --benchmark --mirror                       # mirror the physical display instead of a virtual display
   ./build.sh run --target=android --benchmark --apk-only --layout=tv         # skip Rust JNI rebuild
   ./build.sh run --target=android --benchmark --no-build --device=<serial>   # install/launch existing APK on a specific device
   ```

5. **Incremental Android commands:**
   When iterating only on Kotlin/Compose UI or only on Rust JNI code, run the sub-steps separately:
   ```sh
   ./build.sh android-rust --benchmark   # rebuild Rust .so libraries + copy libc++_shared.so only
   ./build.sh android-assets             # sync assets/locales & assets/icons into Android resources
   ./build.sh android-apk --benchmark    # sync assets and run Gradle without recompiling Rust
   ```

---

## Build, test and check commands

```sh
./build.sh test
./build.sh check
```

```powershell
.\build.ps1 test
.\build.ps1 check
```

`run` builds `amuseic-auth-helper` before launching `AMuseic`. On macOS/Linux, `./build.sh test` runs unit tests for `amuseic-core`, `amuseic-api`, `amuseic-lyrics`, `amuseic-musickit`, `amuseic-playback`, `amuseic-engine`, `amuseic-android`, and `amuseic-auth-helper` (plus `amuseic-app` when Qt 6 is found), and `./build.sh check` checks `amuseic-app`, `amuseic-auth-helper`, `amuseic-engine`, and `amuseic-android` alongside optional `qmllint`. On Windows, `.\build.ps1 test` covers the core desktop crates (`amuseic-core`, `amuseic-api`, `amuseic-lyrics`, `amuseic-musickit`, `amuseic-playback`). See [Contributing](../CONTRIBUTING.md) for targeted Cargo commands.
