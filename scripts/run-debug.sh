#!/usr/bin/env bash
# Builds and runs AMuseic with the debug control channel on, saving full
# stderr to target/amuseic-debug-<timestamp>.log while the terminal shows only
# the app's own log lines. Pass --headless to run offscreen (no window), or
# --hidden on macOS for the normal renderer behind an invisible window.
# See docs/debugging.md.
set -euo pipefail

profile="debug"
show_all=0
headless=0
hidden=0
for arg in "$@"; do
    case "$arg" in
        --release) profile="release" ;;
        --all) show_all=1 ;;
        --headless) headless=1 ;;
        --hidden) hidden=1 ;;
        -h|--help)
            echo "usage: $0 [--release] [--all] [--headless] [--hidden]"
            exit 0
            ;;
        *)
            echo "unknown argument: $arg" >&2
            exit 2
            ;;
    esac
done

root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$root"

# aqtinstall puts Qt under .build-tools, which build.sh does not search. In a
# git worktree that directory lives in the main checkout.
main_root="$root"
common_dir="$(git -C "$root" rev-parse --path-format=absolute --git-common-dir 2>/dev/null || true)"
[[ -n "$common_dir" ]] && main_root="$(dirname "$common_dir")"
if [[ -z "${QMAKE:-}" ]]; then
    for candidate in "$root"/.build-tools/qt/*/macos/bin/qmake \
        "$main_root"/.build-tools/qt/*/macos/bin/qmake \
        "$HOME"/Qt/*/macos/bin/qmake; do
        if [[ -x "$candidate" ]]; then
            export QMAKE="$candidate"
            break
        fi
    done
fi
if [[ -n "${QMAKE:-}" && -z "${QSB_PATH:-}" ]]; then
    qsb="$(dirname "$QMAKE")/qsb"
    [[ -x "$qsb" ]] && export QSB_PATH="$qsb"
fi

build_args=(build)
[[ "$profile" == "release" ]] && build_args+=(--release)
build_log="target/amuseic-build-${profile}.log"
mkdir -p target
echo "building ($profile)…"
if ! ./build.sh "${build_args[@]}" >"$build_log" 2>&1; then
    tail -40 "$build_log" >&2
    echo "build failed; full output in $build_log" >&2
    exit 1
fi

binary="target/$profile/AMuseic"
port="${AMUSEIC_DEBUG_PORT:-4789}"
log="target/amuseic-debug-$(date +%Y%m%d-%H%M%S).log"

echo "log file:  $log"
echo "channel:   http://127.0.0.1:$port  (scripts/amuseic-debug state)"
echo

if (( headless )); then
    export QT_QPA_PLATFORM="offscreen:configfile=$root/scripts/headless-screen.json"
fi
if (( hidden )); then
    export AMUSEIC_HIDDEN_WINDOW=1
fi
# Debug binaries are unsigned, so Keychain would ask for the login password on each launch.
export AMUSEIC_NO_KEYCHAIN=1
AMUSEIC_DEBUG_PORT="$port" "$binary" 2>"$log" &
app_pid=$!
cleanup() {
    kill "$tail_pid" 2>/dev/null || true
    kill "$app_pid" 2>/dev/null || true
}
trap cleanup EXIT INT TERM

if (( show_all )); then
    tail -n +1 -F "$log" &
else
    # In a pipeline $! would be grep's PID, and tail would outlive the script.
    tail -n +1 -F "$log" > >(grep --line-buffered -E '^\[amuseic') &
fi
tail_pid=$!

wait "$app_pid" || true
echo
echo "app exited; full log: $log"
