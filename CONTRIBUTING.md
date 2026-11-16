# Contributing to Audroid

Thanks for your interest! Audroid tests what **real TalkBack** does, so most changes need a real
device or emulator to verify. This guide covers setup, conventions and how changes land.

## Before you start

- For anything bigger than a small fix, please open an issue first so we can agree on the approach.
- Audroid supports **Jetpack Compose only** (no View system support is planned).

## Development setup

You need:

- **Android Studio** (its bundled JDK is the one we build with), Android SDK with platform 36.
- An **emulator or device with TalkBack installed**. Not every system image ships TalkBack.
  Known good: API 36.1 `google_apis_playstore` x86_64 (TalkBack 16.0 preinstalled).

```bash
# use Android Studio's JDK (adjust the path for your OS)
export JAVA_HOME="/path/to/Android Studio/jbr"

./gradlew build      # compile, JVM unit tests, detekt: must pass before every commit
```

Instrumentation tests drive TalkBack on the connected device. While they run, **do not touch the
emulator**: a stray tap is a real TalkBack gesture and will change the result.

> The build is being set up; some commands above may not exist yet on `main`.

## Branches

Work on a branch named after the kind of change, using Conventional Commit types:

```
feat/<short-description>     fix/<...>     refactor/<...>     perf/<...>
test/<...>    docs/<...>    build/<...>    ci/<...>    chore/<...>
```

## Commits

- [Conventional Commits](https://www.conventionalcommits.org/), **one line**, no body:
  `feat(compose): add assertStaysInWindow`
- Scopes: `driver`, `core`, `compose`, `gradle-plugin`, `sample`, `build`, `deps`, `release`, `docs`.
- Breaking API changes get a `!`: `feat(compose)!: rename walkScreen to walk`.
- Keep commits small and logical. Each one should pass `./gradlew build`.

## Changelog

Every pull request with a **user-visible change** adds a line to [`CHANGELOG.md`](CHANGELOG.md)
under `## [Unreleased]`, in the right group (`Added`, `Changed`, `Deprecated`, `Removed`, `Fixed`,
`Security`). Write it for people using the library. Breaking changes need a short migration note.
Tests, CI and internal refactors do not need an entry.

## Pull requests

- Fill in the PR template.
- The PR title must be a valid one-line Conventional Commit: PRs are **squash-merged**, and the
  title becomes the commit on `main`.
- Describe how you verified the change, including the device, API level and TalkBack version for
  anything that touches device behavior.

## Versioning and releases

Audroid follows [Semantic Versioning](https://semver.org/). While the version is `0.x`, minor
releases may contain breaking changes (always documented in the changelog). All artifacts share
one version, set in `gradle.properties`. Releases are tagged `vX.Y.Z` by the maintainer.

## Code style

- Kotlin, checked by detekt (including formatting). Fix findings rather than suppressing them; a
  suppression needs a one-line reason. `./gradlew detekt --auto-correct` fixes formatting.
- Keep it lean: the least code that fully solves the problem, no speculative abstractions.
- **Comments are rare.** Public API gets short KDoc: what it does and what it does **not** prove.
  Elsewhere, no comments except a one-line `// Why: ...` for behavior the code cannot explain
  (usually a TalkBack or Android quirk). No commented-out code, dividers or TODOs; open an issue
  instead.
- No fixed sleeps: wait for a condition with a timeout.
- Keep accessibility failures (`AssertionError` subtypes) separate from environment problems
  (TalkBack missing, device not ready).

## Reporting bugs and security issues

- Bugs: use the issue form; it asks for the device, API level, TalkBack version and the failure
  output, which we need to reproduce anything.
- Security issues: please **do not** open a public issue. See [`SECURITY.md`](SECURITY.md).

By participating you agree to follow the [Code of Conduct](CODE_OF_CONDUCT.md).
