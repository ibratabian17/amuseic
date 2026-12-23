#!/bin/sh
# Runs rustc unchanged. Cargo hashes this file's path into the names of workspace crates only,
# which keeps each worktree's crates apart in a shared build directory.
exec "$@"
