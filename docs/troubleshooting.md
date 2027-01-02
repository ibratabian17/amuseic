# Troubleshooting

## Build cannot find Qt

Run the prerequisite check for your platform:

```sh
./build.sh doctor
```

```powershell
.\build.ps1 doctor
```

Install Qt 6.7 or newer (**6.12** recommended), including Qt Quick/QML, Qt
Multimedia, Qt SVG, and Qt Shader Tools. If discovery still fails, point the
build helper at the correct Qt 6 executables:

```sh
QMAKE=/path/to/qmake6 ./build.sh doctor
QMAKE=/path/to/qmake6 QSB_PATH=/path/to/qsb ./build.sh build
```

```powershell
$env:QT_DIR   = "C:\Qt\6.12.0\msvc2022_64"
$env:QMAKE    = "$env:QT_DIR\bin\qmake.exe"
$env:QSB_PATH = "$env:QT_DIR\bin\qsb.exe"
.\build.ps1 build --release
```

Full per-platform setup steps (including `aqtinstall` for Qt 6.12) are in
[Installation](installation.md).

## Shader build fails

The app build compiles shaders with Qt's `qsb` tool. Install the Qt Shader
Tools component (Qt 6.7+) or set `QSB_PATH` to the matching executable. Check
that `qmake` and `qsb` come from compatible Qt installations.

## Linux build fails with missing headers or linker errors

Building on Linux requires system development headers in addition to Qt 6:
ALSA (`libasound2-dev` / `alsa-lib-devel`), D-Bus (`libdbus-1-dev` /
`dbus-devel`), libsecret (`libsecret-1-dev` / `libsecret-devel`), GTK 3 and
WebKitGTK 4.1 (`libgtk-3-dev` + `libwebkit2gtk-4.1-dev` /
`webkit2gtk4.1-devel`), OpenGL, Vulkan, and `xkbcommon`. See the distro package
lists in [Installation](installation.md#linux).

If you installed Qt 6 via `aqtinstall`, make sure `QT_PLUGIN_PATH`,
`QML2_IMPORT_PATH`, and `LD_LIBRARY_PATH` point to your `$QT_DIR` when running
the binary directly.

## macOS Intel (`x86_64`) build fails linking ONNX Runtime

Intel macOS builds require an ONNX Runtime `1.23.2` `x86_64` dylib. Set
`ORT_LIB_LOCATION` to the directory containing `libonnxruntime*.dylib` and
export `ORT_PREFER_DYNAMIC_LINK=1` before running `./build.sh build` or
`./build.sh bundle`.

## Windows build or `windeployqt` fails

Run `.\build.ps1` from a **Developer PowerShell for VS 2022** prompt matching
your target architecture (`x64` or `ARM64`) so `cl.exe`, `link.exe`, and
`rc.exe` are on `PATH`. Verify that your Qt kit (`msvc2022_64` vs
`msvc2022_arm64`) matches your Rust target toolchain.

## Sign-in does not complete

Confirm that the sign-in webview can reach Apple authorization services, then
retry. If the flow remains unavailable, the sign-in dialog provides a manual
Media User Token import option. Keep the token private. Remove and re-add the
account only if necessary; signing out clears the app's authorized session.

## Playback does not start

Check that you are signed in, that your Apple Music subscription is active for
subscription content, and that the item is available in your storefront.
For Lossless playback, make sure **Enable Lossless Audio** is turned on in
Settings → Playback. If you signed in via Apple Music Web instead of the
default Apple Account sign-in, either switch to Apple Account sign-in or verify
that the Apple Music Android Wrapper is running and configured in Settings →
Integrations. Playback quality and supported media can vary by content and
device. If a problem persists, include the app version, platform, item type and
a redacted error message in a bug report.

## Cast devices do not appear

Ensure your computer and the target speaker or TV are on the same local
network, and that your firewall allows mDNS (UDP 5353) and SSDP (UDP 1900)
discovery as well as incoming connections to the local cast audio server. Open
the **Speakers & TVs** picker in the player bar and refresh the scan.

## The iPhone can't connect to AMuseic on Windows

Windows Firewall blocks the shortcut unless AMuseic is allowed. If the first
firewall prompt was cancelled, or answered from an account without administrator
rights, Windows blocks AMuseic and does not ask again.

1. In Windows Security, open **Firewall & network protection** and choose
   **Allow an app through firewall**.
2. Click **Change settings** and find **AMuseic**. If it is not listed, add
   `AMuseic.exe` with **Allow another app**.
3. Tick the network type your Wi-Fi uses, **Private** or **Public**. Windows
   shows the type in the properties of the Wi-Fi network.

Windows remembers this for the folder `AMuseic.exe` is in, so a copy in another
folder has to be allowed again.

To test the connection, open `http://` followed by the address from AMuseic in
Safari on the iPhone. This pauses AMuseic. Text that starts with `{` means the
connection works. If Safari can't connect either, check that the iPhone is not on
a guest Wi-Fi network, which often keeps devices apart.

## Sing Mode is unavailable

Open Settings → Playback and check the status shown below Sing Mode. First-time
setup needs a network connection to download the model and enough local storage
to cache it. Try a different listed backend if the selected backend cannot
load the model on your system. Remove the model cache from Settings → Advanced
to retry a fresh setup.

## Lyrics are missing

Not every item has lyrics or translations. Check that the lyrics panel is open
and try enabling external lyrics in Settings. External providers must be
reachable; results and timing can differ by source.

## Settings do not appear to persist

Check that the settings directory is writable. See
[Configuration](configuration.md) for the path used by your platform. Avoid
editing the JSON file while AMuseic is running.

## QML lint reports errors but `./build.sh check` succeeds

The current build helper does not propagate `qmllint` failures and only passes
Main, page and component QML files to the linter. Review the command output and
run the appropriate Qt lint tool directly for the affected file.

## Android build fails with missing SDK, NDK, or Rust targets

Run `./build.sh doctor` to see which Android prerequisites are missing. Ensure
`ANDROID_HOME` (or `~/Library/Android/sdk` on macOS / `~/Android/Sdk` on Linux),
an Android NDK under `$ANDROID_HOME/ndk/`, `cargo-ndk`, and the Rust targets
(`aarch64-linux-android`, `armv7-linux-androideabi`, `x86_64-linux-android`) are
installed. To build only one ABI locally, set `AMUSEIC_ANDROID_ABIS=arm64-v8a`.

## Android release build fails with missing signing credentials

`./build.sh android --release` requires `AMUSEIC_KEYSTORE_PATH`,
`AMUSEIC_KEYSTORE_PASSWORD`, `AMUSEIC_KEY_ALIAS`, and `AMUSEIC_KEY_PASSWORD`.
For a local R8-minified build signed with the debug key, use
`./build.sh android --benchmark` instead.

## `./build.sh run --target=android` virtual display fails

Virtual display testing (`--layout=phone|tablet|tv`) requires **scrcpy 3.0+**
with `--new-display` support. If your `scrcpy` version is older or the device
rejects virtual displays, pass `--mirror` to mirror the physical screen instead.
