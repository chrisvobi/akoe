# Changelog

All notable changes to Akoe are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project
adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html). While the version is `0.x`,
minor releases may contain breaking changes; they are always listed under **Changed** or
**Removed** with a migration note.

## [Unreleased]

### Added

- `AkoeRunListener` restores TalkBack, accessibility and text-to-speech settings when the test run
  ends. Register it with the instrumentation argument
  `listener=io.github.chrisvobi.akoe.core.AkoeRunListener`.
- `AkoeEnvironmentError` reports device setup problems (TalkBack or the driver missing, a driver
  APK from another Akoe version, TalkBack not starting, the app not authorized) separately from
  accessibility failures.
- `AkoeConfig` sets how long a swipe takes (200 ms), how long TalkBack must stay quiet before a
  step counts as finished (500 ms) and the longest a step may take (3 s).

[Unreleased]: https://github.com/chrisvobi/akoe/commits/main
