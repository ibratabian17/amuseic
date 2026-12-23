# Source from the repo root before running cargo. In a linked git worktree on macOS or Linux,
# shares compiled dependencies with the main checkout and the other worktrees through the
# main checkout's target. Does nothing in a main checkout, or when CARGO_BUILD_BUILD_DIR is set.
# Never point cargo clippy at that directory: it replaces the wrapper, so worktrees would mix.
# vendor/kotone-rs is outside the workspace, so set CARGO_BUILD_BUILD_DIR=target to edit it.
share_worktree_build() {
    [[ -z "${CARGO_BUILD_BUILD_DIR:-}" ]] || return 0
    case "$(uname -s)" in
        Darwin|Linux) ;;
        *) return 0 ;;
    esac
    local git_dir common_dir
    # Source archives have no git metadata.
    git_dir="$(git rev-parse --path-format=absolute --git-dir 2>/dev/null)" || return 0
    common_dir="$(git rev-parse --path-format=absolute --git-common-dir)"
    [[ "${git_dir}" != "${common_dir}" ]] || return 0

    export CARGO_BUILD_BUILD_DIR="${common_dir%/*}/target"
    export CARGO_BUILD_RUSTC_WORKSPACE_WRAPPER="${PWD}/scripts/rustc-workspace-wrapper.sh"
}
share_worktree_build
