# Changelog

All notable changes to Audroid are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project
adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html). While the version is `0.x`,
minor releases may contain breaking changes; they are always listed under **Changed** or
**Removed** with a migration note.

## [Unreleased]

### Added

- `AudroidRunListener` restores TalkBack, accessibility and text-to-speech settings when the test run
  ends. Register it with the instrumentation argument
  `listener=io.github.chrisvobi.audroid.core.AudroidRunListener`.
- `AudroidEnvironmentError` reports device setup problems (TalkBack or the driver missing, a driver
  APK from another Audroid version, TalkBack not starting, the app not authorized) separately from
  accessibility failures.

[Unreleased]: https://github.com/chrisvobi/audroid/commits/main
