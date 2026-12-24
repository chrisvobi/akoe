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
text-to-speech settings after the run, even when a flavor or the command line sets its own `listener` argument.
Only app modules (`com.android.application`) and runs without Android Test Orchestrator are supported; the build
fails otherwise. Orchestrator runs each test in a new process, which would restart TalkBack for every test.

Akoe is published to Maven Central under `io.github.chrisvobi.akoe` (from the first release on), so
`pluginManagement` and `dependencyResolutionManagement` need `mavenCentral()` in their repositories, as new Android
projects have.

To test composables in a library module (`com.android.library`), set Akoe up by hand: add
`androidTestImplementation("io.github.chrisvobi.akoe:akoe-compose:<version>")` and
`androidTestUtil("io.github.chrisvobi.akoe:akoe-driver:<version>")`, put
`<queries><package android:name="io.github.chrisvobi.akoe.driver" /></queries>` in `src/androidTest/AndroidManifest.xml`,
set `testInstrumentationRunnerArguments["listener"] = "io.github.chrisvobi.akoe.core.AkoeRunListener"` and
`testOptions.targetSdk` (without it, Android shows an "older version of Android" dialog over the test).

If a test class also uses `GrantPermissionRule`, or another rule that uses `UiAutomation`, give that rule a lower
`order` than `AkoeRule`: `@get:Rule(order = 0)` and `@get:Rule(order = 1)`. It turns TalkBack off, so `AkoeRule` starts
TalkBack again before each test, which takes a few seconds. UiAutomator does the same when a test first uses it: set
`Configurator.getInstance().uiAutomationFlags = UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES` before.

## Supported devices

Checked by running the sample suite on Google Play emulator images:

| Android | TalkBack | Sample suite | Differences |
| --- | --- | --- | --- |
| 16 (API 36) | 16.0 | 36/36 | — (the version the suite is written for) |
| 14 (API 34) | 12.2 | 29/29, 7 skipped | Speech grouping; keyboard; long lists |
| 11 (API 30) | 12.2 | 29/29, 7 skipped | Speech grouping; keyboard; long lists |
| 9 (API 28) | 7.2 | 29/29, 7 skipped | Speech grouping; keyboard; long lists |
| 8.0 (API 26) | 7.2 | 29/29, 7 skipped, when TalkBack does not crash | Speech grouping; keyboard; long lists; crash, see below |

The sample suite is written for TalkBack 16. On older TalkBack it skips the seven tests that expect TalkBack 16's
keyboard and long-list behaviour; Akoe reports what the older TalkBack actually does.

What differs on TalkBack 7.2 and 12.2:

- **Speech:** they say "Save, Button" as one text where TalkBack 16 says "Save" and "Button". `assertSpeech`,
  `assertStopsSpeak` and `Stop.says` match whole pieces of speech, so the same test passes on all three.
- **Keyboard:** swiping "next" from a text field does not move into the on-screen keyboard; TalkBack wraps inside the
  app instead.
- **Long lists:** after scrolling a `LazyColumn`, TalkBack sometimes focuses the newly shown last row, then goes on
  from the row after the one it left (…, 25, 39, 26, …). A walk still covers every row, with the last one in that place,
  so `assertOrder` can fail. Many walks on Android 9, some on Android 8.0, about one in ten on TalkBack 12.2. Real users
  of these versions hear the same order.
- **Collapsing top bars (7.2):** in a Compose test, TalkBack 7.2 can jump to the top of the screen the first time it
  scrolls a list under a collapsing top bar, so the walk ends `LOOP` before the lower rows. It does not without the
  Compose test rule.
- **Tutorial (7.2):** the first time TalkBack 7.2 is turned on it opens its tutorial; when Akoe turns TalkBack off at
  the end of a run, the tutorial says "TalkBack Disabled". It goes away when TalkBack is turned on again.
- **Crash when turned off (7.2):** TalkBack 7.2 sometimes crashes as Akoe turns it off: after a run, or (seen on API 26)
  between tests when another rule uses `UiAutomation`, see Setup. Android then does not start it again until the device
  restarts, and every later test fails with "TalkBack did not turn on touch exploration". Restart the emulator and run
  again.

The Play Store images for API 26 to 34 do not ship TalkBack; install "Android Accessibility Suite" from the Play
Store first (API 26 and 28 get TalkBack 7.2, API 30 and 34 get 12.2). Keep the emulator's screen on during a run
(`adb shell svc power stayon true` and `adb emu power ac on`): with the screen off TalkBack does not start.

Akoe also runs for a secondary Android user (work profiles are untested). TalkBack installed from the Play Store is installed
for the main user only; `adb shell pm install-existing --user <id> com.google.android.marvin.talkback` adds it for
another user. The first run for a new user can fail while that user's apps are still starting; run again.

On a device that is still starting or short of CPU, a 200 ms swipe can take seconds, and TalkBack then often ignores it.
Akoe reports that as an `AkoeEnvironmentError` ("The swipe right took 711 ms instead of 200 ms ..."), not as an
accessibility failure. Wait until the device has finished starting, or give the emulator more CPU, and run again.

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
  long `LazyColumn` that TalkBack scrolls, with Compose 1.13's `junit4.v2` activity rule and the `junit4` empty rule.
- [CardListTest](sample/src/androidTest/kotlin/io/github/chrisvobi/akoe/sample/CardListTest.kt): a long list whose cards
  hold their own buttons, under a collapsing top bar.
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
adb exec-out run-as <app package> cat /data/user/0/<app package>/files/akoe/<Test>.<method>-<hash>.json > <Test>.<method>.json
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
