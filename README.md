# Akoe

**Test what TalkBack actually does on Android — from Kotlin, JUnit and Jetpack Compose.**

The name comes from ακοή, Greek for "hearing".

Akoe drives the real, unmodified TalkBack screen reader from Android instrumentation tests:
it swipes and double-taps the way a TalkBack user does, records where TalkBack's focus lands and
what it says, and lets you assert on it.

```kotlin
@Test
fun searchButtonIsReachable() {
    akoe.walkScreen()
        .assertReaches(hasTestTag("search-button"))
        .assertSkips(hasTestTag("decorative-image"))
}
```

- Compose only · minSdk 26 · Apache 2.0
- Needs a device or emulator with TalkBack installed, see [Supported devices](docs/devices.md).

> **0.1.0, the first release, is not on Maven Central yet.** Everything below already works from a local build: run
> `./gradlew publishToMavenLocal` in a clone of this repository, add `mavenLocal()` next to `mavenCentral()` in both
> repository blocks, and use version `0.1.0-SNAPSHOT`.

## Documentation

| Page | What is in it |
| --- | --- |
| This page | Setup and your first test |
| [Writing tests](docs/writing-tests.md) | Lists, dialogs and sheets, Back and the keyboard, single composables, Intents, other rules, library modules, every call a test can make, examples |
| [Troubleshooting](docs/troubleshooting.md) | Setup errors, what a failure tells you, known limits |
| [Supported devices](docs/devices.md) | Android and TalkBack versions, and what differs between them |
| API docs of [akoe-compose](https://javadoc.io/doc/io.github.chrisvobi.akoe/akoe-compose) and [akoe-core](https://javadoc.io/doc/io.github.chrisvobi.akoe/akoe-core) | Every class and function. Online with the first release; until then, build them with `./gradlew dokkaGenerate` |

## Setup

Apply the plugin to your app module, in `build.gradle.kts`:

```kotlin
plugins {
    id("com.android.application")
    id("io.github.chrisvobi.akoe") version "0.1.0"
}
```

`pluginManagement` and `dependencyResolutionManagement` in `settings.gradle.kts` need `mavenCentral()` in their
repositories, as new Android projects have.

That is the whole setup for testing your app's activities. The plugin adds `akoe-compose` to your android tests, which
brings Compose's `ui-test-junit4`, JUnit 4 and the AndroidX test runner. Only `createComposeRule()`, which tests a
composable without an activity, needs [one more dependency](docs/writing-tests.md#composables-without-an-activity).

The plugin also installs Akoe's driver APK before `connectedAndroidTest` runs, lets the app under test see the driver and
registers `AkoeRunListener`, which restores the device's TalkBack and text-to-speech settings after the run. If your app
sets no `testInstrumentationRunner`, the plugin sets `androidx.test.runner.AndroidJUnitRunner`. It keeps a runner you set
yourself, e.g. for Hilt; that one must extend `AndroidJUnitRunner`.

Only app modules (`com.android.application`) and runs without Android Test Orchestrator are supported; the build
fails otherwise. Orchestrator runs each test in a new process, which would restart TalkBack for every test.

If the build fails, see [Setup errors](docs/troubleshooting.md#setup-errors). To test composables in a library module, see
[Library modules](docs/writing-tests.md#library-modules).

## Your first test

Put this in `src/androidTest/kotlin/` (or `java/`), with your own activity and a text from its screen:

```kotlin
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import io.github.chrisvobi.akoe.compose.AkoeRule
import org.junit.Rule
import org.junit.Test

class FirstTalkBackTest {
    private val compose = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val akoe = AkoeRule(compose)

    @Test
    fun talkBackReachesTheTitle() {
        val walk = akoe.walkScreen()
        println(walk)
        walk.assertReaches(hasText("Notes"))
    }
}
```

**Only `AkoeRule` gets `@get:Rule`.** It runs the Compose rule itself, after TalkBack is on. With `@get:Rule` on both, the
test fails with "Only a single call to `runTest` can be performed during one test".

If Compose marks `createAndroidComposeRule` as deprecated, import it from `androidx.compose.ui.test.junit4.v2` instead;
Akoe works with both.

Start an emulator that has TalkBack, run `./gradlew connectedDebugAndroidTest`, and do not touch the emulator during the
run. You do not need to turn TalkBack on. A test takes from 15 seconds to a few minutes, about a second per swipe. If the
app asks for a permission when it starts, grant it first, see [Other rules](docs/writing-tests.md#other-rules).

`println(walk)` shows what TalkBack said, also when the test passes. That is the quickest way to learn what to assert, and to
notice a test that passes without checking anything:

```
The walk ended EDGE_THEN_WRAP after 4 stops:
  1. ["Notes", "Heading"]
  2. ["Delete all", "Button", "Double-tap to activate"]
  3. ["Milk", "In list"]
  4. ["New note", "Button. Out of list", "Double-tap to activate"]
```

It goes to the device log under the tag `System.out`. Gradle saves the log of each test in
`<module>/build/outputs/androidTest-results/connected/<variant>/<device>/logcat-<class>-<method>.txt`.

Next: [test lists, dialogs and sheets](docs/writing-tests.md), [turn animations off](docs/writing-tests.md#long-lists) if
TalkBack skips rows of a long list, see the [sample app's tests](docs/writing-tests.md#examples), or find
out [why a test fails](docs/troubleshooting.md#when-a-test-fails).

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
