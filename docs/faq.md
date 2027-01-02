# Frequently asked questions

## Is AMuseic made by Apple?

No. AMuseic is an independent, unofficial project and is not affiliated with,
endorsed by or sponsored by Apple Inc.

## Do I need an Apple Music subscription?

An Apple account is needed to sign in, and an active Apple Music subscription
is required for subscription playback. The availability of individual content
and features depends on Apple Music and the account's storefront.

## What does Sing Mode do?

Sing Mode uses audio processing to lower the vocal component of the current
track. It is not a separate karaoke catalog and cannot guarantee that vocals
will be fully removed. See [Sing Mode](features/sing-mode.md).

## Why is a Sing Mode download needed?

The vocal-separation model (HTDemucs or UVR-MDX-NET) is downloaded and cached
the first time Sing Mode is enabled. Cached models can be removed in Settings →
Playback or Settings → Advanced.

## Why are lyrics missing or not synchronized?

Lyrics and their timing depend on the selected track and available lyric
source. Try enabling external lyrics in Settings → Lyrics, switching between
the YouLyPlus and yourLyrics renderers, and checking the configured translation
or romanization provider for that track.

## Where are preferences and credentials stored?

Preferences are stored in the platform-specific settings path described in
[Configuration](configuration.md). On desktop, credentials use the platform
keychain when available, with an encrypted fallback file; on Android,
credentials are encrypted with AES-256-GCM backed by the Android Keystore.

## Which operating systems are supported?

Desktop: macOS (`arm64`, Intel `x86_64`), Linux (`x86_64`, `aarch64`), and
Windows (`x64`, `arm64`), with build and bundling helpers in
[`build.sh`](../build.sh) (macOS/Linux) and [`build.ps1`](../build.ps1)
(Windows). Mobile & TV: Android 8.0+ phones, tablets, and Android TV
(`arm64-v8a`, `armeabi-v7a`, `x86_64`), with prebuilt APKs on GitHub Releases
and source builds via `./build.sh android`.

## Where can I download a release?

Prebuilt bundles for macOS, Linux, Windows, and Android / Android TV are
published on the repository's GitHub Releases page (including tagged stable
releases and rolling `nightly` prereleases). You can also build from source
using [Installation](installation.md).
