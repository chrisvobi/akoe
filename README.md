# Akoe

**Test what TalkBack actually does — from Kotlin, JUnit and Jetpack Compose, for Android.**

The name comes from ακοή, Greek for "hearing".

Akoe drives the real, unmodified TalkBack screen reader from Android instrumentation tests:
it swipes and double-taps the way a TalkBack user does, records where TalkBack's focus lands and
what it says, and lets you assert on it.

```kotlin
val compose = createAndroidComposeRule<MainActivity>()
@get:Rule val akoe = AkoeRule(compose)

@Test fun searchButton_isReachable() {
    akoe.walkScreen()
        .assertReaches(hasTestTag("search-button"))
        .assertSkips(hasTestTag("decorative-image"))
}
```

> **Status: in development.** The API above is the target shape, proven in a proof of concept;
> it is not published yet.

- Compose only · minSdk 26 · Apache 2.0
- Requires a device or emulator with TalkBack installed.

## Building

Akoe builds with JDK 17 or newer; the JDK bundled with Android Studio (`jbr`) works.

```bash
./gradlew build                    # compile, unit tests and detekt (the check every change must pass)
./gradlew detekt --auto-correct    # fix formatting findings
./gradlew dokkaGenerate            # API docs in build/dokka/html
```

## Contributing

Contributions are welcome — see [CONTRIBUTING.md](CONTRIBUTING.md). Changes are listed in the
[changelog](CHANGELOG.md). Please follow the [Code of Conduct](CODE_OF_CONDUCT.md), and report
security issues as described in [SECURITY.md](SECURITY.md).

## License

[Apache License 2.0](LICENSE)

Android is a trademark of Google LLC.
