#!/usr/bin/env bash
set -euo pipefail

# Amuseic build helper for macOS, Linux, and Windows (Git Bash / MSYS2).
# Auto-discovers Rust and Qt 6 (qmake6 / qmake) so contributors can build, test,
# run, and bundle the app without manually hunting for Qt paths.
# On native Windows PowerShell, use .\build.ps1 instead.

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "${ROOT_DIR}"

export CARGO_INCREMENTAL=0
source scripts/worktree-build-env.sh

PROFILE="debug"
CMD="build"
EXTRA_ARGS=()

# ---------------------------------------------------------------------------
# Output helpers
# ---------------------------------------------------------------------------
if [[ -t 1 ]]; then
    BOLD=$'\033[1m'
    GREEN=$'\033[32m'
    YELLOW=$'\033[33m'
    RED=$'\033[31m'
    CYAN=$'\033[36m'
    RESET=$'\033[0m'
else
    BOLD="" GREEN="" YELLOW="" RED="" CYAN="" RESET=""
fi

info()  { printf "%s==>%s %s\n" "${CYAN}${BOLD}" "${RESET}" "$*"; }
ok()    { printf "%s[ok]%s %s\n" "${GREEN}${BOLD}" "${RESET}" "$*"; }
warn()  { printf "%s[warn]%s %s\n" "${YELLOW}${BOLD}" "${RESET}" "$*" >&2; }
die()   { printf "%s[error]%s %s\n" "${RED}${BOLD}" "${RESET}" "$*" >&2; exit 1; }

usage() {
    cat <<EOF
${BOLD}AMuseic Build Helper${RESET}

Usage:
  ./build.sh [command] [options] [-- <app-args>...]

Commands:
  build       Build amuseic-app and amuseic-auth-helper (default)
  run         Build and launch amuseic-app
  test        Run Rust unit tests (amuseic-app only when Qt 6 is found)
  check       Run cargo check (and qmllint if installed)
  bundle        Build a distributable app bundle (macOS .app, Linux AppDir/AppImage, Windows zip)
  android       Build Android Rust JNI libraries and APK (debug by default, --benchmark, or --release)
  android-rust  Build Android Rust JNI libraries (.so) only
  android-assets Sync desktop locales and SVG icons into Android generated resources
  android-apk   Build Android APK via Gradle without rebuilding Rust JNI libraries
  doctor        Verify Rust, Qt 6 (qmake6), C++ toolchain, and optional Android prerequisites
  help          Show this help message

Options:
  --release   Build with --release optimizations (Android requires release keystore)
  --benchmark Build with --release optimizations + R8 minification, signed with debug key
  --debug     Build with debug profile (default)
  -h, --help  Show this help message

Environment:
  QMAKE                   Override path to Qt 6 qmake6 / qmake (auto-detected if unset)
  QSB_PATH                Override path to Qt Shader Baker qsb (auto-detected if unset)
  MACOS_SIGN_IDENTITY     macOS codesign identity (auto-detects "AMuseic", else ad-hoc)
  AMUSEIC_KEYSTORE_PATH   Android release keystore path (required for android --release)
  AMUSEIC_KEYSTORE_PASSWORD Android release keystore password
  AMUSEIC_KEY_ALIAS       Android release key alias
  AMUSEIC_KEY_PASSWORD    Android release key password

Examples:
  ./build.sh doctor
  ./build.sh build --release
  ./build.sh run
  ./build.sh test
  ./build.sh bundle --release
  ./build.sh android-rust --release
  ./build.sh android-assets
  ./build.sh android-apk
  ./build.sh android
EOF
}

# ---------------------------------------------------------------------------
# Argument parsing
# ---------------------------------------------------------------------------
while [[ $# -gt 0 ]]; do
    case "$1" in
        build|run|test|check|bundle|android|android-rust|android-assets|android-apk|doctor|help)
            CMD="$1"
            shift
            ;;
        --release)
            PROFILE="release"
            shift
            ;;
        --benchmark)
            PROFILE="benchmark"
            shift
            ;;
        --debug)
            PROFILE="debug"
            shift
            ;;
        -h|--help)
            usage
            exit 0
            ;;
        --)
            shift
            EXTRA_ARGS+=("$@")
            break
            ;;
        *)
            EXTRA_ARGS+=("$1")
            shift
            ;;
    esac
done

if [[ "${CMD}" == "help" ]]; then
    usage
    exit 0
fi

# ---------------------------------------------------------------------------
# Toolchain discovery
# ---------------------------------------------------------------------------
OS_NAME="$(uname -s)"
IS_WINDOWS=0
case "${OS_NAME}" in
    MINGW*|MSYS*|CYGWIN*) IS_WINDOWS=1 ;;
esac

find_qmake6() {
    if [[ -n "${QMAKE:-}" ]]; then
        if [[ -x "${QMAKE}" ]]; then
            echo "${QMAKE}"
            return 0
        fi
        die "QMAKE is set to '${QMAKE}', but it is not executable."
    fi

    local candidates=(
        "$(command -v qmake6 2>/dev/null || true)"
        "/opt/homebrew/opt/qt/bin/qmake6"
        "/opt/homebrew/opt/qt@6/bin/qmake6"
        "/usr/local/opt/qt/bin/qmake6"
        "/usr/local/opt/qt@6/bin/qmake6"
        "/usr/lib/qt6/bin/qmake"
        "/usr/lib/x86_64-linux-gnu/qt6/bin/qmake"
        "/usr/lib/aarch64-linux-gnu/qt6/bin/qmake"
        "/usr/bin/qmake6"
        "/usr/bin/qmake-qt6"
    )

    if [[ "${IS_WINDOWS}" -eq 1 ]]; then
        candidates+=(
            "/c/msys64/ucrt64/bin/qmake6.exe"
            "/c/msys64/mingw64/bin/qmake6.exe"
            "/c/msys64/clang64/bin/qmake6.exe"
        )
        if [[ -d "/c/Qt" ]]; then
            while IFS= read -r p; do
                candidates+=("$p")
            done < <(find "/c/Qt" -maxdepth 4 -type f \( -name "qmake6.exe" -o -name "qmake.exe" \) 2>/dev/null | sort -r)
        fi
    fi

    # Also check common Qt Online Installer locations in $HOME/Qt
    if [[ -d "${HOME}/Qt" ]]; then
        while IFS= read -r p; do
            candidates+=("$p")
        done < <(find "${HOME}/Qt" -maxdepth 4 -type f \( -name "qmake6" -o -name "qmake" -o -name "qmake6.exe" -o -name "qmake.exe" \) 2>/dev/null | sort -r)
    fi

    for c in "${candidates[@]}"; do
        [[ -n "${c}" && -x "${c}" ]] || continue
        if "${c}" --version 2>/dev/null | grep -qE "Qt version 6\."; then
            echo "${c}"
            return 0
        fi
    done

    # Fallback: check if `qmake` on PATH is Qt 6
    local qmake_path
    qmake_path="$(command -v qmake 2>/dev/null || true)"
    if [[ -n "${qmake_path}" ]] && "${qmake_path}" --version 2>/dev/null | grep -qE "Qt version 6\."; then
        echo "${qmake_path}"
        return 0
    fi

    return 1
}

print_qt_install_hint() {
    echo "" >&2
    echo "Qt 6 (qmake6) was not found. Install Qt 6 for your platform:" >&2
    case "${OS_NAME}" in
        Darwin)
            echo "  brew install qt" >&2
            ;;
        Linux)
            echo "  Ubuntu/Debian: sudo apt install qt6-base-dev qt6-declarative-dev qt6-multimedia-dev qt6-svg-dev qt6-shader-baker qml6-module-* libwebkit2gtk-4.1-dev" >&2
            echo "  Fedora:        sudo dnf install qt6-qtbase-devel qt6-qtdeclarative-devel qt6-qtmultimedia-devel qt6-qtsvg-devel qt6-qtshadertools-devel webkit2gtk4.1-devel" >&2
            echo "  Arch:          sudo pacman -S qt6-base qt6-declarative qt6-multimedia qt6-svg qt6-shadertools webkit2gtk-4.1" >&2
            ;;
        MINGW*|MSYS*|CYGWIN*)
            echo "  Windows:       Install Qt 6.7+ (MSVC 2022 64-bit) with Qt Multimedia, Qt SVG, and Qt Shader Tools," >&2
            echo "                 or run .\\build.ps1 from Developer PowerShell for VS." >&2
            ;;
    esac
    echo "Or set QMAKE=/path/to/qmake6 and re-run." >&2
}

require_rust() {
    command -v cargo >/dev/null 2>&1 || die "cargo not found. Install Rust via https://rustup.rs"
    command -v rustc >/dev/null 2>&1 || die "rustc not found. Install Rust via https://rustup.rs"
}

find_android_sdk() {
    local candidates=(
        "${ANDROID_HOME:-}"
        "${ANDROID_SDK_ROOT:-}"
        "${HOME}/Library/Android/sdk"
        "${HOME}/Android/Sdk"
    )
    for c in "${candidates[@]}"; do
        if [[ -n "${c}" && -d "${c}" ]]; then
            echo "${c}"
            return 0
        fi
    done
    return 1
}

find_android_ndk() {
    local candidates=(
        "${ANDROID_NDK_HOME:-}"
        "${NDK_HOME:-}"
        "${ANDROID_NDK_ROOT:-}"
    )
    for c in "${candidates[@]}"; do
        if [[ -n "${c}" && -d "${c}" ]]; then
            echo "${c}"
            return 0
        fi
    done
    local sdk
    if sdk="$(find_android_sdk 2>/dev/null)" && [[ -d "${sdk}/ndk" ]]; then
        local latest
        latest="$(find "${sdk}/ndk" -mindepth 1 -maxdepth 1 -type d | sort -r | head -n 1)"
        if [[ -n "${latest}" ]]; then
            echo "${latest}"
            return 0
        fi
    fi
    return 1
}

android_abis() {
    local raw="${AMUSEIC_ANDROID_ABIS:-arm64-v8a,armeabi-v7a,x86_64}"
    local IFS=','
    local abi
    for abi in ${raw}; do
        abi="${abi// /}"
        [[ -n "${abi}" ]] && echo "${abi}"
    done
}

android_rust_target_for_abi() {
    case "$1" in
        arm64-v8a)   echo "aarch64-linux-android" ;;
        armeabi-v7a) echo "armv7-linux-androideabi" ;;
        x86_64)      echo "x86_64-linux-android" ;;
        *) die "Unsupported Android ABI: $1 (expected arm64-v8a, armeabi-v7a, or x86_64)" ;;
    esac
}

android_sysroot_triple_for_abi() {
    case "$1" in
        arm64-v8a)   echo "aarch64-linux-android" ;;
        armeabi-v7a) echo "arm-linux-androideabi" ;;
        x86_64)      echo "x86_64-linux-android" ;;
        *) die "Unsupported Android ABI: $1" ;;
    esac
}

copy_android_libcxx() {
    local out_dir="$1"
    shift
    local ndk
    ndk="$(find_android_ndk 2>/dev/null)" || {
        warn "Android NDK not found; skipping libc++_shared.so copy."
        return 0
    }
    local sysroot
    sysroot="$(find "${ndk}/toolchains/llvm/prebuilt" -maxdepth 2 -type d -name sysroot 2>/dev/null | head -n 1)"
    [[ -n "${sysroot}" ]] || return 0
    local abi triple
    for abi in "$@"; do
        triple="$(android_sysroot_triple_for_abi "${abi}")"
        if [[ -f "${sysroot}/usr/lib/${triple}/libc++_shared.so" ]]; then
            mkdir -p "${out_dir}/${abi}"
            cp -f "${sysroot}/usr/lib/${triple}/libc++_shared.so" "${out_dir}/${abi}/libc++_shared.so"
        fi
    done
}

require_qt() {
    local found
    if ! found="$(find_qmake6)"; then
        print_qt_install_hint
        exit 1
    fi
    export QMAKE="${found}"
}

cargo_profile_flag() {
    if [[ "${PROFILE}" == "release" || "${PROFILE}" == "benchmark" ]]; then
        echo "--release"
    fi
}

resolve_macos_sign_identity() {
    if [[ -n "${MACOS_SIGN_IDENTITY:-}" ]]; then
        echo "${MACOS_SIGN_IDENTITY}"
        return 0
    fi
    if command -v security >/dev/null 2>&1 \
        && security find-identity -p codesigning 2>/dev/null | grep -Fq '"AMuseic"'; then
        echo "AMuseic"
        return 0
    fi
    echo "-"
}

sign_macos_binaries() {
    [[ "${OS_NAME}" == "Darwin" ]] || return 0
    command -v codesign >/dev/null 2>&1 || return 0
    local sign_id
    sign_id="$(resolve_macos_sign_identity)"
    [[ "${sign_id}" != "-" ]] || return 0

    local bin_dir="${CARGO_TARGET_DIR:-target}/${PROFILE}"
    info "Signing macOS binaries with '${sign_id}'..."
    if [[ -f "${bin_dir}/amuseic-auth-helper" ]]; then
        codesign --force --sign "${sign_id}" \
            --identifier "com.amuseic.app.auth-helper" \
            -r="designated => identifier \"com.amuseic.app.auth-helper\" and certificate leaf[subject.CN] = \"${sign_id}\"" \
            "${bin_dir}/amuseic-auth-helper"
    fi
    if [[ -f "${bin_dir}/AMuseic" ]]; then
        codesign --force --sign "${sign_id}" \
            --identifier "com.amuseic.app" \
            -r="designated => identifier \"com.amuseic.app\" and certificate leaf[subject.CN] = \"${sign_id}\"" \
            "${bin_dir}/AMuseic"
    fi
}

# ---------------------------------------------------------------------------
# Commands
# ---------------------------------------------------------------------------
cmd_doctor() {
    info "Checking AMuseic build prerequisites (${OS_NAME})..."

    if command -v rustc >/dev/null 2>&1; then
        ok "rustc: $(rustc --version)"
    else
        warn "rustc not found (install from https://rustup.rs)"
    fi

    if command -v cargo >/dev/null 2>&1; then
        ok "cargo: $(cargo --version)"
    else
        warn "cargo not found"
    fi

    if qm="$(find_qmake6 2>/dev/null)"; then
        local qver
        qver="$("${qm}" --version | tr '\n' ' ' | sed 's/  */ /g')"
        ok "Qt 6 qmake: ${qm} (${qver})"
        local qt_bins
        qt_bins="$("${qm}" -query QT_HOST_BINS 2>/dev/null || true)"
        if [[ -n "${QSB_PATH:-}" && -x "${QSB_PATH}" ]]; then
            ok "qsb: ${QSB_PATH}"
        elif [[ -n "${qt_bins}" && ( -x "${qt_bins}/qsb" || -x "${qt_bins}/qsb.exe" ) ]]; then
            ok "qsb: ${qt_bins}/qsb"
        elif command -v qsb >/dev/null 2>&1; then
            ok "qsb: $(command -v qsb)"
        else
            warn "Qt Shader Baker (qsb) not found (install Qt Shader Tools or set QSB_PATH)"
        fi
    else
        warn "Qt 6 qmake6 not found"
        print_qt_install_hint
    fi

    if command -v clang++ >/dev/null 2>&1; then
        ok "C++ compiler: $(clang++ --version | head -n 1)"
    elif command -v g++ >/dev/null 2>&1; then
        ok "C++ compiler: $(g++ --version | head -n 1)"
    elif [[ "${IS_WINDOWS}" -eq 1 ]] && command -v cl.exe >/dev/null 2>&1; then
        ok "C++ compiler: cl.exe (MSVC)"
    else
        warn "No C++ compiler (clang++ or g++) found"
    fi

    if [[ "${OS_NAME}" == "Linux" ]]; then
        if command -v pkg-config >/dev/null 2>&1 && pkg-config --exists webkit2gtk-4.1; then
            ok "webkit2gtk-4.1: $(pkg-config --modversion webkit2gtk-4.1)"
        else
            warn "webkit2gtk-4.1 development headers not found (required to build amuseic-auth-helper on Linux)"
        fi
    fi

    if command -v qmllint >/dev/null 2>&1; then
        ok "qmllint: $(command -v qmllint)"
    else
        warn "qmllint not found (optional, used by ./build.sh check)"
    fi

    if sdk="$(find_android_sdk 2>/dev/null)"; then
        ok "Android SDK: ${sdk}"
        if [[ -d "${sdk}/ndk" ]] && find "${sdk}/ndk" -mindepth 1 -maxdepth 1 -type d | grep -q .; then
            local latest_ndk
            latest_ndk="$(find "${sdk}/ndk" -mindepth 1 -maxdepth 1 -type d | sort -r | head -n 1)"
            ok "Android NDK: ${latest_ndk}"
        else
            warn "Android NDK not found under ${sdk}/ndk (optional, needed for ./build.sh android)"
        fi
    else
        warn "Android SDK not found (optional, set ANDROID_HOME for ./build.sh android)"
    fi

    if cargo ndk --version >/dev/null 2>&1; then
        ok "cargo-ndk: $(cargo ndk --version)"
    else
        warn "cargo-ndk not found (optional, install with: cargo install cargo-ndk)"
    fi

    if command -v rustup >/dev/null 2>&1; then
        local installed_targets
        installed_targets="$(rustup target list --installed 2>/dev/null || true)"
        if grep -qx "aarch64-linux-android" <<< "${installed_targets}" \
            && grep -qx "armv7-linux-androideabi" <<< "${installed_targets}" \
            && grep -qx "x86_64-linux-android" <<< "${installed_targets}"; then
            ok "Android Rust targets: aarch64-linux-android, armv7-linux-androideabi, x86_64-linux-android"
        else
            warn "Android Rust targets missing (optional, run: rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android)"
        fi
    fi
}

cmd_test() {
    require_rust
    # Test binaries are unsigned, so Keychain would ask for the login password.
    export AMUSEIC_NO_KEYCHAIN=1
    local packages=(-p amuseic-core -p amuseic-api -p amuseic-lyrics -p amuseic-musickit -p amuseic-playback -p amuseic-engine -p amuseic-android -p amuseic-auth-helper)
    if [[ -n "${QMAKE:-}" ]] || find_qmake6 >/dev/null; then
        require_qt
        packages+=(-p amuseic-app)
    else
        warn "Qt 6 not found, skipping the amuseic-app tests. Set QMAKE to include them."
    fi
    info "Running workspace unit tests..."
    cargo test "${packages[@]}" ${EXTRA_ARGS[@]+"${EXTRA_ARGS[@]}"}
    ok "All unit tests passed."
}

cmd_check() {
    require_rust
    require_qt
    info "Running cargo check (QMAKE=${QMAKE})..."
    cargo check -p amuseic-app -p amuseic-auth-helper -p amuseic-engine -p amuseic-android
    if command -v qmllint >/dev/null 2>&1; then
        info "Running qmllint on QML files..."
        qmllint crates/amuseic-app/qml/Main.qml crates/amuseic-app/qml/singletons/*.qml crates/amuseic-app/qml/components/*.qml crates/amuseic-app/qml/pages/*.qml crates/amuseic-app/qml/overlays/*.qml crates/amuseic-app/qml/chrome/*.qml
    fi
    ok "Check completed."
}

cmd_build() {
    require_rust
    require_qt
    local flag
    flag="$(cargo_profile_flag)"
    info "Building AMuseic (${PROFILE}, QMAKE=${QMAKE})..."
    # shellcheck disable=SC2086
    cargo build ${flag} -p amuseic-app -p amuseic-auth-helper ${EXTRA_ARGS[@]+"${EXTRA_ARGS[@]}"}
    sign_macos_binaries
    if [[ "${IS_WINDOWS}" -eq 1 ]]; then
        ok "Build succeeded -> target/${PROFILE}/AMuseic.exe"
    else
        ok "Build succeeded -> target/${PROFILE}/AMuseic"
    fi
}

cmd_run() {
    require_rust
    require_qt
    local flag
    flag="$(cargo_profile_flag)"
    if [[ "${OS_NAME}" == "Darwin" ]] && [[ "$(resolve_macos_sign_identity)" != "-" ]]; then
        info "Building and signing AMuseic (${PROFILE}, QMAKE=${QMAKE})..."
        # shellcheck disable=SC2086
        cargo build ${flag} -p amuseic-app -p amuseic-auth-helper
        sign_macos_binaries
        exec "${CARGO_TARGET_DIR:-target}/${PROFILE}/AMuseic" ${EXTRA_ARGS[@]+"${EXTRA_ARGS[@]}"}
    fi
    info "Building auth helper and running AMuseic (${PROFILE}, QMAKE=${QMAKE})..."
    # shellcheck disable=SC2086
    cargo build ${flag} -p amuseic-auth-helper
    # shellcheck disable=SC2086
    cargo run ${flag} -p amuseic-app -- ${EXTRA_ARGS[@]+"${EXTRA_ARGS[@]}"}
}

cmd_bundle() {
    require_rust
    require_qt
    if [[ "${OS_NAME}" == "Darwin" ]]; then
        info "Running scripts/bundle-macos.sh (${PROFILE})..."
        bash "${ROOT_DIR}/scripts/bundle-macos.sh" "${PROFILE}"
    elif [[ "${OS_NAME}" == "Linux" ]]; then
        info "Running scripts/bundle-linux.sh (${PROFILE})..."
        bash "${ROOT_DIR}/scripts/bundle-linux.sh" "${PROFILE}"
    elif [[ "${IS_WINDOWS}" -eq 1 ]]; then
        info "Running scripts/bundle-windows.ps1 (${PROFILE})..."
        if command -v pwsh >/dev/null 2>&1; then
            pwsh -NoProfile -ExecutionPolicy Bypass -File "${ROOT_DIR}/scripts/bundle-windows.ps1" -Profile "${PROFILE}"
        elif command -v powershell.exe >/dev/null 2>&1; then
            powershell.exe -NoProfile -ExecutionPolicy Bypass -File "${ROOT_DIR}/scripts/bundle-windows.ps1" -Profile "${PROFILE}"
        else
            die "PowerShell not found; run .\\build.ps1 bundle --${PROFILE} from PowerShell instead."
        fi
    else
        die "App bundling is not automated for ${OS_NAME}. Use './build.sh build --release'."
    fi
}

cmd_android_rust() {
    require_rust
    cargo ndk --version >/dev/null 2>&1 \
        || die "cargo-ndk not found. Install with: cargo install cargo-ndk"
    local abis=() target_flags=() missing_targets=() abi target
    while IFS= read -r abi; do
        [[ -n "${abi}" ]] || continue
        abis+=("${abi}")
        target_flags+=(-t "${abi}")
    done < <(android_abis)
    [[ ${#abis[@]} -gt 0 ]] || die "AMUSEIC_ANDROID_ABIS resolved to an empty ABI list."

    if command -v rustup >/dev/null 2>&1; then
        local installed_targets
        installed_targets="$(rustup target list --installed 2>/dev/null || true)"
        for abi in "${abis[@]}"; do
            target="$(android_rust_target_for_abi "${abi}")"
            if ! grep -qx "${target}" <<< "${installed_targets}"; then
                missing_targets+=("${target}")
            fi
        done
        if [[ ${#missing_targets[@]} -gt 0 ]]; then
            die "Missing Android Rust targets. Run: rustup target add ${missing_targets[*]}"
        fi
    fi
    local sdk
    if [[ -z "${ANDROID_HOME:-}" && -z "${ANDROID_SDK_ROOT:-}" ]] && sdk="$(find_android_sdk 2>/dev/null)"; then
        export ANDROID_HOME="${sdk}"
    fi
    local out_dir="${ROOT_DIR}/android/app/src/main/jniLibs"
    local flag
    flag="$(cargo_profile_flag)"
    info "Building Android Rust JNI libraries (${PROFILE}: ${abis[*]})..."
    # shellcheck disable=SC2086
    cargo ndk \
        --platform 26 \
        "${target_flags[@]}" \
        -o "${out_dir}" \
        build ${flag} -p amuseic-android ${EXTRA_ARGS[@]+"${EXTRA_ARGS[@]}"}
    copy_android_libcxx "${out_dir}" "${abis[@]}"
    ok "Built JNI libraries -> ${out_dir}"
}

cmd_android_assets() {
    command -v python3 >/dev/null 2>&1 \
        || die "python3 not found (required to sync Android locales and SVG icons)."
    info "Syncing desktop locales and SVG icons into Android resources..."
    python3 "${ROOT_DIR}/scripts/sync-android-assets.py"
}

cmd_android_apk() {
    cmd_android_assets
    local sdk
    if [[ -z "${ANDROID_HOME:-}" && -z "${ANDROID_SDK_ROOT:-}" ]]; then
        sdk="$(find_android_sdk 2>/dev/null)" \
            || die "Android SDK not found. Set ANDROID_HOME or install Android Studio."
        export ANDROID_HOME="${sdk}"
    fi
    if [[ -z "${JAVA_HOME:-}" ]] && ! command -v java >/dev/null 2>&1; then
        local studio_jbr="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
        if [[ -d "${studio_jbr}" ]]; then
            export JAVA_HOME="${studio_jbr}"
            export PATH="${JAVA_HOME}/bin:${PATH}"
        fi
    fi
    local task="assembleDebug"
    local apk_path="${ROOT_DIR}/android/app/build/outputs/apk/debug/app-debug.apk"
    if [[ "${PROFILE}" == "release" ]]; then
        task="assembleRelease"
        apk_path="${ROOT_DIR}/android/app/build/outputs/apk/release/app-release.apk"
    elif [[ "${PROFILE}" == "benchmark" ]]; then
        task="assembleBenchmark"
        apk_path="${ROOT_DIR}/android/app/build/outputs/apk/benchmark/app-benchmark.apk"
    fi
    if [[ -x "${ROOT_DIR}/android/gradlew" ]]; then
        info "Running Gradle ${task} (ANDROID_HOME=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}})..."
        (cd "${ROOT_DIR}/android" && ./gradlew "${task}")
    elif command -v gradle >/dev/null 2>&1; then
        info "Running gradle ${task} (ANDROID_HOME=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}})..."
        (cd "${ROOT_DIR}/android" && gradle "${task}")
    else
        die "Gradle wrapper (android/gradlew) and gradle CLI not found."
    fi
    if [[ -f "${apk_path}" ]]; then
        ok "Built Android APK -> ${apk_path}"
    else
        ok "Android build completed (${task})."
    fi
}

cmd_android() {
    cmd_android_rust
    cmd_android_apk
}

case "${CMD}" in
    doctor)       cmd_doctor ;;
    test)         cmd_test ;;
    check)        cmd_check ;;
    build)        cmd_build ;;
    run)          cmd_run ;;
    bundle)       cmd_bundle ;;
    android-rust)   cmd_android_rust ;;
    android-assets) cmd_android_assets ;;
    android-apk)    cmd_android_apk ;;
    android)        cmd_android ;;
esac
