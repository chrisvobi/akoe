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
- Needs a device or emulator with TalkBack installed, see [Supported devices](#supported-devices).

> **0.1.0, the first release, is not on Maven Central yet.** Everything below already works from a local build: run
> `./gradlew publishToMavenLocal` in a clone of this repository, add `mavenLocal()` next to `mavenCentral()` in both
> repository blocks, and use version `0.1.0-SNAPSHOT`.

[Setup](#setup) · [Your first test](#your-first-test) · [Lists, dialogs and sheets](#lists-dialogs-and-sheets) ·
[What a test can call](#what-a-test-can-call) · [When a test fails](#when-a-test-fails) ·
[Known limits](#known-limits) · [Supported devices](#supported-devices)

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

That is the whole setup. You need no test dependencies of your own: `akoe-compose`, which the plugin adds to your
android tests, brings Compose's `ui-test-junit4`, JUnit 4 and the AndroidX test runner. The plugin also installs Akoe's
driver APK before `connectedAndroidTest` runs, lets the app under test see the driver and registers `AkoeRunListener`,
which restores the device's TalkBack and text-to-speech settings after the run. If your app sets no
`testInstrumentationRunner`, the plugin sets `androidx.test.runner.AndroidJUnitRunner`. It keeps a runner you set yourself,
e.g. for Hilt; that one must extend `AndroidJUnitRunner`.

Only app modules (`com.android.application`) and runs without Android Test Orchestrator are supported; the build
fails otherwise. Orchestrator runs each test in a new process, which would restart TalkBack for every test.

**If the build fails with "Could not resolve androidx.concurrent:concurrent-futures"**, your app uses an older version of
that library than the test libraries need, and Android requires the same one in both. Raise it in the debug app:

```kotlin
dependencies {
    debugImplementation("androidx.concurrent:concurrent-futures:1.2.0")
}
```

<details>
<summary>Testing composables in a library module</summary>

The plugin does not support `com.android.library`, so set Akoe up by hand. In the module's `build.gradle.kts`:

```kotlin
android {
    defaultConfig {
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        testInstrumentationRunnerArguments["listener"] = "io.github.chrisvobi.akoe.core.AkoeRunListener"
    }
    // Without it, Android shows an "older version of Android" dialog over the test.
    testOptions.targetSdk = 36
}

dependencies {
    androidTestImplementation("io.github.chrisvobi.akoe:akoe-compose:0.1.0")
    androidTestUtil("io.github.chrisvobi.akoe:akoe-driver:0.1.0")
}
```

and in `src/androidTest/AndroidManifest.xml`:

```xml
<manifest xmlns:android="http://schemas.android.com/apk/res/android">
    <queries>
        <package android:name="io.github.chrisvobi.akoe.driver" />
    </queries>
</manifest>
```

</details>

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
run. You do not need to turn TalkBack on. A test takes from 15 seconds to a few minutes, about a second per swipe.

`println(walk)` shows what TalkBack said, also when the test passes. That is the quickest way to learn what to assert, and to
notice a test that passes without checking anything:

```
The walk ended EDGE_THEN_WRAP after 4 stops:
  1. [Notes, Heading]
  2. [Delete all, Button, Double-tap to activate]
  3. [Milk, In list]
  4. [New note, Button. Out of list, Double-tap to activate]
```

It goes to the device log under the tag `System.out`. Gradle saves the log of each test in
`<module>/build/outputs/androidTest-results/connected/<variant>/<device>/logcat-<class>-<method>.txt`.

## Lists, dialogs and sheets

A walk scrolls lists by itself, because TalkBack does. For dialogs and sheets, `session { }` drives TalkBack one gesture
at a time:

```kotlin
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performTextInput
import io.github.chrisvobi.akoe.compose.AkoeRule
import io.github.chrisvobi.akoe.compose.assertSpeech
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource

class NotesTalkBackTest {
    private val compose = createAndroidComposeRule<MainActivity>()

    // Runs before AkoeRule starts the activity: seed data or skip onboarding here.
    @get:Rule(order = 0)
    val seed = object : ExternalResource() {
        override fun before() {
            Notes.replaceAll(List(30) { "Note ${it + 1}" })
        }
    }

    @get:Rule(order = 1)
    val akoe = AkoeRule(compose)

    @Test
    fun everyNoteIsReadInOrder() {
        // Up to 100 swipes each way by default; a longer list needs more.
        val walk = akoe.walkScreen(maxSteps = 200)

        walk.assertOrder(hasText("Note 1"), hasText("Note 15"), hasText("Note 30"))
        walk.stopFor(hasText("New note")).assertSpeech("New note", "Button")
        assertTrue("$walk", walk.stops.any { it.says("Note 7") })
    }

    @Test
    fun theDeleteDialogKeepsFocusAndGivesItBack() {
        akoe.session {
            navigateTo { it.says("Delete all") }
            activate()
            walkWindow()
                .assertStaysInWindow()
                .assertStopsSpeak("Delete all notes?", "Cancel", "Delete")
            navigateTo { it.says("Cancel") }
            activate()
            assertFocused(hasText("Delete all"))
        }
    }

    @Test
    fun aNoteCanBeAddedInTheSheet() {
        akoe.session {
            navigateTo { it.says("New note") }
            activate()
            walkWindow().assertStaysInWindow()
            compose.onNode(hasSetTextAction()).performTextInput("Bread")
            navigateTo { it.says("Save") }
            activate()
        }
        akoe.walkScreen().assertReaches(hasText("Bread"))
    }
}
```

- **Compose test calls and TalkBack steps mix freely**, like `performTextInput` above. A Compose call proves nothing about
  TalkBack: `performClick()` works on a button TalkBack never reaches. TalkBack scrolls lists as it goes, so a row you saw before may
  be gone from the Compose tree; check it with a walk.
- **Focus after a dialog, a sheet or Back** often lands on another element, such as the first one on the screen, unless
  the app moves it back. The last line of the dialog test then fails, and that is a real accessibility bug.
- **`assertStopsSpeak` takes one text for every stop** of the whole walk. To check that a certain node says something, use
  `stopFor(matcher).assertSpeech(...)`; to check that any stop does, `walk.stops.any { it.says("...") }`.
- **`says` and `assertSpeech` match whole pieces**, case-sensitive: `says("disabled")` matches "Button. disabled", and
  `says("Save")` does not match "Save draft".
- **`focusOnTag(tag)` jumps straight to a node.** It needs `Modifier.semantics { testTagsAsResourceId = true }` on a parent
  in the app's code, and does not reach into dialogs. Without that, swipe there:
  `navigateTo { akoe.matches(it, hasTestTag(tag)) }`. The matchers (`hasTestTag`, `hasText`, ...) need no such setup.

### Other rules

Rules that prepare the app or the device get a lower `order` than `AkoeRule`, like `seed` above. With Hilt,
`HiltAndroidRule` is `order = 0` and `AkoeRule` is `order = 1`.

If the app asks for a runtime permission when it starts, grant it first, or the prompt covers the app. `GrantPermissionRule`
needs `androidTestImplementation("androidx.test:rules:1.7.0")`:

```kotlin
@get:Rule(order = 0)
val permission = GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS)

@get:Rule(order = 1)
val akoe = AkoeRule(createAndroidComposeRule<MainActivity>())
```

`GrantPermissionRule`, like every rule that uses `UiAutomation`, turns TalkBack off, so `AkoeRule` starts it again before
each test, which takes a few seconds. UiAutomator does the same when a test first uses it: set
`Configurator.getInstance().uiAutomationFlags = UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES` before.

## What a test can call

On `AkoeRule`:

| Call | What it does |
| --- | --- |
| `walkScreen(maxSteps = 100)` | Swipes back to the top, then through the whole screen; returns a `ScreenWalk` |
| `session { ... }` | Drives TalkBack step by step (next table) and returns the block's result |
| `matches(stop, matcher)` | Whether a Compose matcher matches the node at a stop |

Inside `session { }` (`ScreenSession`):

| Call | What it does |
| --- | --- |
| `navigateNext()`, `navigatePrevious()` | One swipe; returns a `Navigation`: `moved`, `stop` |
| `navigateTo(maxSteps = 100) { stop -> ... }` | Swipes "next" until a stop fits; returns it, or fails |
| `activate()` | Double-taps the focused node |
| `walkWindow(maxSteps = 100)` | Walks the window that has focus, e.g. a dialog; returns a `ScreenWalk` |
| `assertFocused(matcher)` | Waits for focus to settle, then checks where it is |
| `navigateNext().assertIs(matcher)` | Checks where a swipe left focus |
| `currentFocus()` | The focused node now, without waiting |
| `focusOnTag(tag)` | Jumps to a node to set up a scenario; proves nothing about reaching it |

On a `ScreenWalk`; the assertions return the walk, so they chain:

| Call | What it does |
| --- | --- |
| `assertReaches(matcher)` | TalkBack stopped at a matching node |
| `assertSkips(matcher)` | It exists, and TalkBack did not stop at it |
| `assertOrder(matcher, matcher, ...)` | TalkBack reached them in this order; others may come between |
| `assertStopsSpeak(text, text, ...)` | One text for every stop of the whole walk |
| `assertStaysInWindow()` | Focus never left the window, e.g. the dialog |
| `stopFor(matcher)` | The first `Stop` at a matching node, or fails |
| `stops`, `end`, `exit` | Every `Stop`, why the walk ended (`WalkEnd`), and the stop outside the window that ended it |

A walk that covered the whole screen ends `EDGE_THEN_WRAP` or `WRAP`. The other ends are `LOOP`, `STUCK`, `FOCUS_LOST`,
`OTHER_WINDOW` and `MAX_STEPS`; on those, every assertion except `assertReaches` and `stopFor` fails.

A `Stop` has `speech` (the texts TalkBack said, as a list), `node` (the focused node: `text`, `contentDescription`,
`className`, `bounds`, `isClickable`, ...), `says(text, ...)` and `assertSpeech(text, ...)`. `assertSpeech` is an extension
function: import `io.github.chrisvobi.akoe.compose.assertSpeech`.

`AkoeRule(compose, AkoeConfig(...))` changes how long Akoe swipes and waits, for slow devices.

The full API docs of [akoe-compose](https://javadoc.io/doc/io.github.chrisvobi.akoe/akoe-compose) and
[akoe-core](https://javadoc.io/doc/io.github.chrisvobi.akoe/akoe-core) go online with the first release; until then, build
them with `./gradlew dokkaGenerate`.

## When a test fails

An Akoe failure says what was expected, where TalkBack's focus went and what it said, and which TalkBack
version and API level ran the test. `AkoeRule` also saves every TalkBack step of the failed test as JSON, and the
message ends with where it is. **Only Akoe's own errors save this file**: when your JUnit assertion on `walk.stops` fails,
there is none, so put the walk in its message, like `assertTrue("$walk", ...)` above.

With `./gradlew connectedAndroidTest` the file lands in
`<module>/build/outputs/connected_android_test_additional_output/<variant>/connected/<device>/akoe/`. When `assertReaches` fails, the message also
guesses a likely cause from the Compose semantics (for example a clickable node with no label); it is a heuristic, not
TalkBack's own reasoning.

Run without Gradle (`adb shell am instrument`; the plugin's setup needs no extra arguments), the file stays in the app's
files dir and the message gives the command that pulls it:

```bash
adb exec-out run-as <app package> cat /data/user/0/<app package>/files/akoe/<Test>.<method>-<hash>.json > <Test>.<method>.json
```

`run-as` needs a debuggable app (any debug build). In the file, each step's `startMs`/`endMs` are on the
test's monotonic clock, and each event's `elapsedRealtimeMs` is the device's `SystemClock.elapsedRealtime()`,
so compare times within one base only.

## Known limits

- **TalkBack 16 sometimes jumps to the top of the screen right after it scrolls a list.** It does so without Akoe's Compose
  rule too. The walk then ends early and a test on that list can fail. Seen in about 1 run in 5 on one app, with a horizontal
  list inside a vertical one. Look at the walk in the failure message before blaming the app, and run the test again.
- A walk reads what a user hears by swiping. Akoe has no calls for TalkBack's menus, custom actions or two-finger scrolling.
- Speech is checked in English only.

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
  between tests when another rule uses `UiAutomation`, see [Other rules](#other-rules). Android then does not start it again until the device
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
