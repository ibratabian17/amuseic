---
name: negative-space
description: "Must always apply when writing code that handles required data, network calls, file I/O, or parsing. Make missing or invalid required data fail loud: throw, return a typed error, or surface an error state."
---

# Negative space programming

Prefer explicit failure over silent absence. Make invalid or missing required data loud. Required paths throw, return a typed error, or surface an error state. Soft defaults and optional chaining stay on true domain optionals.

## Strictness by area

| Area | Mode | Rule |
|------|------|------|
| React / frontend components | **A (hard)** | Almost never use `?.` / soft defaults on data you own. Null/undefined on a required path → throw, typed error, or React Query / UI error state. `?.` only for true domain optionals (e.g. middle name, optional avatar). |
| Backend / services / APIs | **A (hard)** | Same: required contracts fail explicitly. Missing values stay visible; null-forgiving and catch-and-ignore stay off those paths. |
| Legacy scripts / glue | **B (prefer fail-loud)** | Default: check + throw/handle on required paths and network results. Allow `?.` when absence is normal for DOM/legacy glue (optional nodes, maybe-missing nested legacy fields). |

## Fallible operations (fetch, I/O, parsing)

When adding `fetch`, other network calls, file/I/O, or parsing that can fail, even if the user did not ask for error handling:

- Handle failure in code: throw, return a Result-like failure, or let React Query own `isError` / `error`.
- Every `await fetch(...)` (or equivalent) gets a failure path.
- Add visible error UI (toast, inline message, error boundary content) only when the feature already has an error surface or the user asked for it. Leave full error UX for those cases.

## Anti-patterns

- Long optional chains on required data: `user?.profile?.name?.toUpperCase()`
- Catch blocks that swallow errors (`catch { return null }` / empty `catch`) without a deliberate, documented recovery
- Defaulting required IDs/config with `||` / `??` in a way that hides a missing value

## Validation pattern

- Parse external data before using it in components.
- Prefer tolerant schemas for legacy endpoints when the UI can recover safely, for example coercing numeric strings and normalizing `null` strings to `""`.
- Fail fast for programmer errors and security-sensitive shapes; fall back only for optional UI data. Aligns with mode **A** in React: optional UI fields may soft-fall back; required shapes must not.
