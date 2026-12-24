#!/usr/bin/env bash
set -euo pipefail

# Builds a properly signed macOS Amuseic.app bundle with Info.plist, AppIcon.icns,
# and the bundled amuseic-auth-helper binary so macOS displays the Amuseic name &
# icon in Dock, Cmd+Tab, and Keychain dialogs and sign-in works standalone.

PROFILE="${1:-release}"
ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
APP_NAME="AMuseic"
BUNDLE_ID="com.amuseic.app"
APP_BUNDLE="${ROOT_DIR}/target/${APP_NAME}.app"
CONTENTS="${APP_BUNDLE}/Contents"
export MACOSX_DEPLOYMENT_TARGET="${MACOSX_DEPLOYMENT_TARGET:-13.0}"

echo "==> Building amuseic-app and amuseic-auth-helper (${PROFILE})..."
TARGET_SUBDIR="${CARGO_BUILD_TARGET:+${CARGO_BUILD_TARGET}/}"
if [[ "${PROFILE}" == "release" ]]; then
    cargo build --release -p amuseic-app -p amuseic-auth-helper
    BIN_DIR="${ROOT_DIR}/target/${TARGET_SUBDIR}release"
else
    cargo build -p amuseic-app -p amuseic-auth-helper
    BIN_DIR="${ROOT_DIR}/target/${TARGET_SUBDIR}debug"
fi

BIN_PATH="${BIN_DIR}/AMuseic"
HELPER_BIN_PATH="${BIN_DIR}/amuseic-auth-helper"

if [[ ! -f "${BIN_PATH}" ]]; then
    echo "Error: expected main binary at ${BIN_PATH}" >&2
    exit 1
fi
if [[ ! -f "${HELPER_BIN_PATH}" ]]; then
    echo "Error: expected auth helper binary at ${HELPER_BIN_PATH}" >&2
    exit 1
fi

echo "==> Assembling ${APP_BUNDLE}..."
# macdeployqt dominates bundle time, so keep the deployed Qt payload between runs.
# Start clean when the Qt install (qmake path + mtime) changed or is unknown.
QT_KEY=""
if [[ -n "${QMAKE:-}" && -f "${QMAKE}" ]]; then
    QT_KEY="${QMAKE}:$(stat -f %m "${QMAKE}")"
fi
QT_KEY_FILE="${ROOT_DIR}/target/.qt-deploy-key"
if [[ -z "${QT_KEY}" || "$(cat "${QT_KEY_FILE}" 2>/dev/null || true)" != "${QT_KEY}" ]]; then
    rm -rf "${APP_BUNDLE}"
fi
mkdir -p "${CONTENTS}/MacOS" "${CONTENTS}/Resources"
rm -f "${CONTENTS}/Resources/AppIcon.icns"
cp "${BIN_PATH}" "${CONTENTS}/MacOS/AMuseic"
cp "${HELPER_BIN_PATH}" "${CONTENTS}/MacOS/amuseic-auth-helper"
chmod +x "${CONTENTS}/MacOS/AMuseic" "${CONTENTS}/MacOS/amuseic-auth-helper"
cp "${ROOT_DIR}/bundle/macos/Info.plist" "${CONTENTS}/Info.plist"

# Bundle libonnxruntime dylib if dynamically linked (e.g. x86_64-apple-darwin).
# Use cp -L because ort-sys's copy-dylibs places symlinks in BIN_DIR pointing
# to the build host's ORT_LIB_LOCATION, which would dangle on other machines.
# Rewrite @rpath/libonnxruntime*.dylib to @executable_path/... before running
# macdeployqt so macdeployqt does not fail trying to resolve @rpath against
# Qt's lib directory alone.
shopt -s nullglob
ORT_DYLIBS=("${BIN_DIR}"/libonnxruntime*.dylib)
if [[ ${#ORT_DYLIBS[@]} -eq 0 && -n "${ORT_LIB_LOCATION:-}" ]]; then
    ORT_DYLIBS=("${ORT_LIB_LOCATION}"/libonnxruntime*.dylib)
fi
if [[ ${#ORT_DYLIBS[@]} -gt 0 ]]; then
    for dylib in "${ORT_DYLIBS[@]}"; do
        base="$(basename "${dylib}")"
        if [[ "${base}" == "libonnxruntime.dylib" && ${#ORT_DYLIBS[@]} -gt 1 ]]; then
            continue
        fi
        cp -L "${dylib}" "${CONTENTS}/MacOS/${base}"
        chmod 755 "${CONTENTS}/MacOS/${base}"
    done
    VERSIONED_ORT=("${CONTENTS}/MacOS"/libonnxruntime.*.dylib)
    if [[ ${#VERSIONED_ORT[@]} -gt 0 && ! -e "${CONTENTS}/MacOS/libonnxruntime.dylib" ]]; then
        ln -sf "$(basename "${VERSIONED_ORT[0]}")" "${CONTENTS}/MacOS/libonnxruntime.dylib"
    fi
    if command -v install_name_tool >/dev/null 2>&1 && command -v otool >/dev/null 2>&1; then
        while IFS= read -r ort_dep; do
            ort_base="${ort_dep#@rpath/}"
            install_name_tool -change "${ort_dep}" "@executable_path/${ort_base}" "${CONTENTS}/MacOS/AMuseic"
        done < <(otool -L "${CONTENTS}/MacOS/AMuseic" | awk '/@rpath\/libonnxruntime.*\.dylib/ { print $1 }')
    fi
fi
shopt -u nullglob

# Deploy Qt 6 frameworks, plugins, and QML modules into the .app bundle
MACDEPLOYQT=""
if [[ -n "${QT_DIR:-}" && -x "${QT_DIR}/bin/macdeployqt" ]]; then
    MACDEPLOYQT="${QT_DIR}/bin/macdeployqt"
elif [[ -n "${QMAKE:-}" && -x "$(dirname "${QMAKE}")/macdeployqt" ]]; then
    MACDEPLOYQT="$(dirname "${QMAKE}")/macdeployqt"
elif command -v macdeployqt >/dev/null 2>&1; then
    MACDEPLOYQT="$(command -v macdeployqt)"
fi

if [[ -n "${MACDEPLOYQT}" ]]; then
    # Qt 6.12's QtGui links QtDBus, but macdeployqt only resolves @rpath dependencies
    # inside the bundle, so pre-copy it for transitive discovery.
    QT_LIB_DIR="$(dirname "${MACDEPLOYQT}")/../lib"
    if [[ -d "${QT_LIB_DIR}/QtDBus.framework" && ! -d "${CONTENTS}/Frameworks/QtDBus.framework" ]]; then
        ditto "${QT_LIB_DIR}/QtDBus.framework" "${CONTENTS}/Frameworks/QtDBus.framework"
    fi
    echo "==> Deploying Qt 6 runtime with ${MACDEPLOYQT}..."
    "${MACDEPLOYQT}" "${APP_BUNDLE}" \
        -qmldir="${ROOT_DIR}/crates/amuseic-app/qml" \
        -qmldir="${ROOT_DIR}/crates/amuseic-lyrics/qml"
    if [[ -n "${QT_KEY}" ]]; then
        echo "${QT_KEY}" > "${QT_KEY_FILE}"
    fi
else
    echo "Warning: macdeployqt not found; Qt 6 frameworks were not bundled." >&2
fi

# Ensure /usr/lib/swift is in LC_RPATH so @rpath/libswift*.dylib (e.g. libswiftCoreMedia.dylib
# on x86_64 macOS) resolves against macOS's built-in Swift runtime in the dyld shared cache.
if command -v install_name_tool >/dev/null 2>&1 && command -v otool >/dev/null 2>&1; then
    if ! otool -l "${CONTENTS}/MacOS/AMuseic" | grep -q "path /usr/lib/swift "; then
        install_name_tool -add_rpath /usr/lib/swift "${CONTENTS}/MacOS/AMuseic"
    fi
fi

# Generate AppIcon.icns (and Assets.car if Xcode actool is available) from Amuseic.icon / app-icon.svg
ICON_BUNDLE="${ROOT_DIR}/bundle/macos/Amuseic.icon"
SVG_SRC="${ROOT_DIR}/bundle/macos/app-icon.svg"

if [[ -d "${ICON_BUNDLE}" ]] && xcrun --find actool >/dev/null 2>&1; then
    echo "==> Compiling Amuseic.icon with actool..."
    xcrun actool "${ICON_BUNDLE}" \
        --compile "${CONTENTS}/Resources" \
        --output-format human-readable-text \
        --notices --warnings \
        --app-icon Amuseic \
        --include-all-app-icons \
        --minimum-deployment-target "${MACOSX_DEPLOYMENT_TARGET}" \
        --platform macosx \
        --output-partial-info-plist "$(mktemp -d)/assetcatalog_generated_info.plist" >/dev/null
fi

if [[ ! -f "${CONTENTS}/Resources/AppIcon.icns" ]]; then
    ICONSET_DIR="$(mktemp -d)/AppIcon.iconset"
    mkdir -p "${ICONSET_DIR}"
    BASE_PNG="$(mktemp -d)/icon_1024.png"

    if command -v rsvg-convert >/dev/null 2>&1; then
        rsvg-convert -w 1024 -h 1024 "${SVG_SRC}" -o "${BASE_PNG}"
    elif command -v qlmanage >/dev/null 2>&1; then
        QL_TMP="$(mktemp -d)"
        qlmanage -t -s 1024 -o "${QL_TMP}" "${SVG_SRC}" >/dev/null 2>&1 || true
        if [[ -f "${QL_TMP}/app-icon.svg.png" ]]; then
            cp "${QL_TMP}/app-icon.svg.png" "${BASE_PNG}"
        fi
    fi

    if [[ -f "${BASE_PNG}" ]] && command -v sips >/dev/null 2>&1 && command -v iconutil >/dev/null 2>&1; then
        for sz in 16 32 128 256 512; do
            sips -z "${sz}" "${sz}" "${BASE_PNG}" --out "${ICONSET_DIR}/icon_${sz}x${sz}.png" >/dev/null
            dbl=$((sz * 2))
            sips -z "${dbl}" "${dbl}" "${BASE_PNG}" --out "${ICONSET_DIR}/icon_${sz}x${sz}@2x.png" >/dev/null
        done
        iconutil -c icns "${ICONSET_DIR}" -o "${CONTENTS}/Resources/AppIcon.icns"
        echo "==> Generated AppIcon.icns"
    else
        echo "Warning: Could not rasterize app-icon.svg into AppIcon.icns (install librsvg or run on macOS)."
    fi
fi

if command -v lipo >/dev/null 2>&1; then
    TARGET_ARCH="$(lipo -archs "${CONTENTS}/MacOS/AMuseic" | awk '{print $1}')"
else
    TARGET_ARCH=""
fi

for fw in \
    QtQuickControls2FluentWinUI3.framework \
    QtQuickControls2FluentWinUI3StyleImpl.framework \
    QtQuickControls2Fusion.framework \
    QtQuickControls2FusionStyleImpl.framework \
    QtQuickControls2Imagine.framework \
    QtQuickControls2ImagineStyleImpl.framework \
    QtQuickControls2Material.framework \
    QtQuickControls2MaterialStyleImpl.framework \
    QtQuickControls2Universal.framework \
    QtQuickControls2UniversalStyleImpl.framework \
    QtQuickControls2Windows.framework \
    QtQuickControls2WindowsStyleImpl.framework \
    QtQuickControls2MacOS.framework \
    QtQuickControls2MacOSStyleImpl.framework \
    QtQuickControls2IOS.framework \
    QtQuickControls2IOSStyleImpl.framework \
    QtQuickControls2Native.framework \
    QtQmlLocalStorage.framework \
    QtSql.framework \
    QtVirtualKeyboard.framework \
    QtPdf.framework; do
    rm -rf "${CONTENTS}/Frameworks/${fw}"
done

if [[ -d "${CONTENTS}/Resources/qml/QtQuick/Controls" ]]; then
    for style in FluentWinUI3 Fusion Imagine Material Universal Windows macOS iOS Native; do
        rm -rf "${CONTENTS}/Resources/qml/QtQuick/Controls/${style}"
        rm -rf "${CONTENTS}/Resources/qml/QtQuick/Controls/${style}Impl"
        style_lower="$(printf '%s' "${style}" | tr '[:upper:]' '[:lower:]')"
        rm -f "${CONTENTS}/PlugIns/quick/libqtquickcontrols2${style_lower}styleplugin.dylib" \
              "${CONTENTS}/PlugIns/quick/libqtquickcontrols2${style_lower}styleimplplugin.dylib"
    done
    rm -rf "${CONTENTS}/Resources/qml/QtQuick/Controls/designer"
fi
rm -rf "${CONTENTS}/PlugIns/quick/libqmllocalstorageplugin.dylib" "${CONTENTS}/Resources/qml/QtQuick/LocalStorage"

rm -rf \
    "${CONTENTS}/PlugIns/sqldrivers" \
    "${CONTENTS}/PlugIns/position" \
    "${CONTENTS}/PlugIns/sensors" \
    "${CONTENTS}/PlugIns/qmltooling" \
    "${CONTENTS}/PlugIns/generic" \
    "${CONTENTS}/PlugIns/networkinformation"

if [[ -d "${CONTENTS}/PlugIns/imageformats" ]]; then
    find "${CONTENTS}/PlugIns/imageformats" -maxdepth 1 -type f \
        ! -name 'libqjpeg.dylib' \
        ! -name 'libqsvg.dylib' \
        ! -name 'libqwebp.dylib' \
        ! -name 'libqgif.dylib' \
        ! -name 'libqicns.dylib' \
        -delete
fi

find "${CONTENTS}/Frameworks" \( -name "Headers" -o -name "PrivateHeaders" -o -name "*.dSYM" \) -prune -exec rm -rf {} + 2>/dev/null || true
find "${CONTENTS}/Resources/qml" -type d -name "designer" -prune -exec rm -rf {} + 2>/dev/null || true
find "${CONTENTS}" -type f \( -name "*.qmltypes" -o -name "*.prl" -o -name "*.a" \) -delete 2>/dev/null || true

if [[ -n "${TARGET_ARCH}" ]]; then
    echo "==> Thinning universal binaries to ${TARGET_ARCH}..."
    find "${CONTENTS}/Frameworks" "${CONTENTS}/PlugIns" "${CONTENTS}/Resources/qml" -type f 2>/dev/null | while IFS= read -r bin_file; do
        info="$(lipo -info "${bin_file}" 2>/dev/null || true)"
        if [[ "${info}" == "Architectures in the fat file:"* && "${info}" == *"${TARGET_ARCH}"* ]]; then
            tmp_thin="${bin_file}.thin.$$"
            if lipo -thin "${TARGET_ARCH}" "${bin_file}" -output "${tmp_thin}" 2>/dev/null; then
                mv -f "${tmp_thin}" "${bin_file}"
            else
                rm -f "${tmp_thin}"
            fi
        fi
    done
fi

if command -v strip >/dev/null 2>&1; then
    find "${CONTENTS}/Frameworks" "${CONTENTS}/PlugIns" "${CONTENTS}/Resources/qml" -type f 2>/dev/null | while IFS= read -r bin_file; do
        if file -b "${bin_file}" 2>/dev/null | grep -q "Mach-O"; then
            strip -x "${bin_file}" 2>/dev/null || true
        fi
    done
fi

if command -v codesign >/dev/null 2>&1; then
    SIGN_IDENTITY="${MACOS_SIGN_IDENTITY:-}"
    if [[ -z "${SIGN_IDENTITY}" ]] && command -v security >/dev/null 2>&1; then
        IDENTITIES="$(security find-identity -p codesigning 2>/dev/null || true)"
        for candidate in "AMuseic" "AMuseic Dev"; do
            if printf '%s\n' "${IDENTITIES}" | grep -Fq "\"${candidate}\""; then
                SIGN_IDENTITY="${candidate}"
                break
            fi
        done
    fi
    if [[ -z "${SIGN_IDENTITY}" ]]; then
        SIGN_IDENTITY="-"
    fi
    if [[ "${SIGN_IDENTITY}" == "-" ]]; then
        echo "==> Applying ad-hoc codesign (${BUNDLE_ID})..."
    else
        echo "==> Signing bundle with '${SIGN_IDENTITY}' (${BUNDLE_ID})..."
    fi
    codesign --force --sign "${SIGN_IDENTITY}" --identifier "${BUNDLE_ID}.auth-helper" "${CONTENTS}/MacOS/amuseic-auth-helper"
    codesign --force --deep --sign "${SIGN_IDENTITY}" --identifier "${BUNDLE_ID}" "${APP_BUNDLE}"
    codesign --verify --deep --strict "${APP_BUNDLE}"
fi

# A pruned framework that is still linked kills the app in dyld at launch, so fail
# the bundle instead of shipping a binary that cannot load.
if command -v otool >/dev/null 2>&1; then
    echo "==> Verifying bundled @rpath dependencies..."
    rpath_list() {
        otool -l "$1" | awk '/cmd LC_RPATH/ { next_line=1; next } next_line && /^[ \t]*path / { sub(/^[ \t]*path /, ""); sub(/ \(offset [0-9]+\)$/, ""); print; next_line=0 }'
    }
    unresolved=0
    # dyld resolves @rpath against the rpaths of the referencing image and of the
    # main executable, so the executable's rpaths apply to every bundled binary.
    exe_rpaths=()
    while IFS= read -r rpath; do
        exe_rpaths+=("${rpath//@executable_path/${CONTENTS}/MacOS}")
    done < <(rpath_list "${CONTENTS}/MacOS/AMuseic")
    while IFS= read -r bin_file; do
        file -b "${bin_file}" | grep -q "Mach-O" || continue
        rpaths=()
        while IFS= read -r rpath; do
            rpath="${rpath//@executable_path/${CONTENTS}/MacOS}"
            rpath="${rpath//@loader_path/$(dirname "${bin_file}")}"
            rpaths+=("${rpath}")
        done < <(rpath_list "${bin_file}")
        rpaths+=("${exe_rpaths[@]}")
        while IFS= read -r dep; do
            dep_path="${dep#@rpath/}"
            resolved=0
            for rpath in "${rpaths[@]}"; do
                # macOS 11+ ships /usr/lib/swift/libswift*.dylib in the dyld shared cache
                # rather than as standalone files on disk.
                if [[ -e "${rpath}/${dep_path}" ]] || [[ "${rpath}" == "/usr/lib/swift" && "${dep_path}" == libswift*.dylib ]]; then
                    resolved=1
                    break
                fi
            done
            if [[ ${resolved} -eq 0 ]]; then
                echo "ERROR: ${bin_file#"${CONTENTS}/"} cannot resolve ${dep}" >&2
                unresolved=1
            fi
        done < <(otool -L "${bin_file}" | awk 'NR > 1 && $1 ~ /^@rpath\// { print $1 }')
    done < <(find "${CONTENTS}" -type f)
    if [[ ${unresolved} -ne 0 ]]; then
        echo "ERROR: bundle has unresolved @rpath dependencies" >&2
        exit 1
    fi
fi

echo "==> Done! Launch with: open \"${APP_BUNDLE}\""
