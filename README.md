# Akoe

**Test what TalkBack actually does on Android — from Kotlin, JUnit and Jetpack Compose.**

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

## Setup

Apply the plugin to your app module:

```kotlin
plugins {
    id("com.android.application")
    id("io.github.chrisvobi.akoe")
}
```

It adds `akoe-compose` to your android tests, installs Akoe's driver APK before `connectedAndroidTest` runs, lets
the app under test see the driver and registers `AkoeRunListener`, which restores the device's TalkBack and
text-to-speech settings after the run. Only app modules (`com.android.application`) and runs without Android Test
Orchestrator are supported; the build fails otherwise. Orchestrator runs each test in a new process, which would
restart TalkBack for every test.

## Examples

The [sample app's tests](sample/src/androidTest/kotlin/io/github/chrisvobi/akoe/sample/) show every feature on
real screens:

- [WalkAssertionsTest](sample/src/androidTest/kotlin/io/github/chrisvobi/akoe/sample/WalkAssertionsTest.kt):
  walk a screen and check what TalkBack reaches, skips and says: labeled, unlabeled and cleared icon buttons, a merged
  card, hidden and decorative content, a disabled button, a dialog.
- [SessionAssertionsTest](sample/src/androidTest/kotlin/io/github/chrisvobi/akoe/sample/SessionAssertionsTest.kt): step
  through a dialog gesture by gesture, and where focus goes when it closes.
- [AkoeRuleTest](sample/src/androidTest/kotlin/io/github/chrisvobi/akoe/sample/AkoeRuleTest.kt) and
  [EmptyComposeRuleTest](sample/src/androidTest/kotlin/io/github/chrisvobi/akoe/sample/EmptyComposeRuleTest.kt): a
  long `LazyColumn` that TalkBack scrolls, with either Compose test rule.
- [KeyboardTest](sample/src/androidTest/kotlin/io/github/chrisvobi/akoe/sample/KeyboardTest.kt): a text field with the
  on-screen keyboard open.

Tests marked `@KnownIssue` show a real accessibility bug and fail on purpose. They are excluded by default; run only
them with `./gradlew :sample:connectedDebugAndroidTest -PknownIssues`. Android Studio's run button applies the same
default filter, so it reports "no tests found" for them.

## When a test fails

An Akoe failure says what was expected, where TalkBack's focus went and what it said, and which TalkBack
version and API level ran the test. `AkoeRule` also saves every TalkBack step of the failed test as JSON, and the
message ends with where it is. With `./gradlew connectedAndroidTest` the file lands in
`<module>/build/outputs/connected_android_test_additional_output/<variant>/connected/<device>/akoe/`. When `assertReaches` fails, the message also
guesses a likely cause from the Compose semantics (for example a clickable node with no label); it is a heuristic, not
TalkBack's own reasoning.

Run without Gradle (`adb shell am instrument`), the file stays in the app's files dir and
the message gives the command that pulls it:

```bash
adb exec-out run-as <app package> cat /data/user/0/<app package>/files/akoe/<Test>.<method>.json > <Test>.<method>.json
```

`run-as` needs a debuggable app (any debug build). In the file, each step's `startMs`/`endMs` are on the
test's monotonic clock, and each event's `elapsedRealtimeMs` is the device's `SystemClock.elapsedRealtime()`,
so compare times within one base only.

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
