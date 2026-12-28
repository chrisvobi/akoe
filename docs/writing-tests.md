# Writing tests

Set Akoe up and run a first test with the [README](../README.md) before you start here.

[Lists, dialogs and sheets](#lists-dialogs-and-sheets) · [Back and the keyboard](#back-and-the-keyboard) ·
[Helper functions](#helper-functions) · [Long lists](#long-lists) ·
[Composables without an activity](#composables-without-an-activity) ·
[Activities that need an Intent](#activities-that-need-an-intent) · [Other rules](#other-rules) ·
[Library modules](#library-modules) · [What a test can call](#what-a-test-can-call) · [Examples](#examples)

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
            compose.onNode(hasSetTextAction() and hasText("Title")).performTextInput("Bread")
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
- **Compose matchers also see the screen behind a dialog or sheet.** `onNode(hasSetTextAction())` alone fails when that
  screen has a text field too, so the sheet test adds the field's label, "Title".
- **Focus after a dialog, a sheet or Back** often lands on another element, such as the first one on the screen, unless
  the app moves it back. The last line of the dialog test then fails, and that is a real accessibility bug.
- **`assertStopsSpeak` takes one text for every stop** of the whole walk. To check that a certain node says something, use
  `stopFor(matcher).assertSpeech(...)`; to check that any stop does, `walk.stops.any { it.says("...") }`.
- **`says` and `assertSpeech` match whole pieces**, case-sensitive: `says("disabled")` matches "Button. disabled", and
  `says("Save")` does not match "Save draft". Printed walks and failure messages put each text TalkBack sent in quotes; a
  piece can be a part of one, between ", " or ". ".
- **`navigateTo` looks at the node TalkBack is on before it swipes.** To go on from one match to the next, such as the
  second of two "Delete" buttons, call `navigateNext()` in between. When a button opens a dialog that has a button of the same name, check that the dialog
  has focus first, e.g. with `walkWindow()`, or `navigateTo` can find the old button again.
- **Right after typing, `navigateTo` returns what TalkBack said while you typed**, e.g. "Editing" and the text. To hear what it
  says on arriving at the field, swipe away and back: `navigateNext()`, then `navigatePrevious().stop`.
- **`focusOnTag(tag)` jumps straight to a node.** It needs `Modifier.semantics { testTagsAsResourceId = true }` on a parent
  in the app's code, and does not reach into dialogs. Without that, swipe there:
  `navigateTo { akoe.matches(it, hasTestTag(tag)) }`. The matchers (`hasTestTag`, `hasText`, ...) need no such setup.

## Back and the keyboard

Akoe has no call for Back; press it from the test, inside `session { }` or outside it:

- `Espresso.pressBack()` does what a user's Back does: it closes an open keyboard, dialog or sheet first. It needs
  `androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")`, which new Android Studio projects have.
- `compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }` needs no dependency, but goes to the
  activity: with a dialog or sheet open it leaves that alone and can close your screen instead.

Then check where focus landed, with `assertFocused` or `navigateTo`, before the next `activate()`.

**Close the keyboard before a walk.** Typing opens it, and TalkBack 16 swipes from the last element of the app into it, so the
walk ends `OTHER_WINDOW`. Press the field's own key with `performImeAction()`, if that closes the keyboard in your app, or call
`Espresso.closeSoftKeyboard()`, which needs the same dependency as `pressBack()`:

```kotlin
compose.onNode(hasSetTextAction()).performTextInput("Milk")
Espresso.closeSoftKeyboard()
akoe.walkScreen().assertReaches(hasText("Milk"))
```

## Helper functions

Steps you repeat fit in extension functions. `ScreenSession` and `ScreenWalk` come from `akoe.compose`, `Stop` from
`akoe.core`:

```kotlin
import io.github.chrisvobi.akoe.compose.ScreenSession
import io.github.chrisvobi.akoe.compose.ScreenWalk
import io.github.chrisvobi.akoe.core.Stop

fun ScreenSession.openWith(button: String): ScreenWalk {
    navigateTo { it.says(button) }
    activate()
    return walkWindow()
}

fun ScreenWalk.stopSaying(text: String): Stop =
    stops.firstOrNull { it.says(text) } ?: throw AssertionError("No stop says \"$text\".\n$this")
```

A dialog test then starts with `openWith("Delete all").assertStaysInWindow()`. Find a stop by what it says, not by
`stop.node.text`: that is null on a row or button that merges its texts, whose words are only in `speech`.

## Long lists

TalkBack can skip rows when a list takes long to scroll, and a Compose test rule makes the scroll animation slower than
it is in the app. If a walk of a long list jumps over rows that are there, for example from row 8 to row 17, turn the
animations off for that test class:

```kotlin
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import io.github.chrisvobi.akoe.compose.AkoeRule
import io.github.chrisvobi.akoe.compose.NoAnimations
import org.junit.Rule

class LongListTalkBackTest {
    @OptIn(ExperimentalTestApi::class)
    private val compose = createAndroidComposeRule<MainActivity>(NoAnimations)

    @get:Rule
    val akoe = AkoeRule(compose)
}
```

`createComposeRule` and `createEmptyComposeRule` take it the same way, and so do the `androidx.compose.ui.test.junit4.v2`
functions in Compose 1.12. From Compose 1.13 the `v2` call is deprecated; pass
`ComposeUiTestConfig(effectContext = NoAnimations, testTimeout = Duration.INFINITE)` instead (`kotlin.time.Duration`).
Without `testTimeout`, Compose then fails every test that takes over a minute, as walks of long lists often do.

It is a trade, so Akoe does not do it for you:

- **With `NoAnimations`** TalkBack skips far fewer rows, but the test does not see what TalkBack does while something is
  animating, such as focus landing on a panel that is fading out. Compose animations jump to their end; your app itself
  does not change. Keep tests of dialogs, sheets and other animated screens in a class without it.
- **Without it** the test is closer to what users get, but a walk of a long list can miss rows that TalkBack reads in the
  app.
- **It does not help when the rows themselves are very slow to compose.** TalkBack then skips rows without a Compose test
  rule too, so users with a slow phone can hit it: make the rows faster.

## Composables without an activity

`createComposeRule()` shows a composable without an activity of yours. It needs one more dependency, which declares the
empty activity it runs in:

```kotlin
dependencies {
    // The version comes from your Compose BOM; without a BOM, add your Compose version.
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
```

Set the content first, then walk:

```kotlin
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import io.github.chrisvobi.akoe.compose.AkoeRule
import io.github.chrisvobi.akoe.compose.assertSpeech
import org.junit.Rule
import org.junit.Test

class SaveBarTest {
    private val compose = createComposeRule()

    @get:Rule
    val akoe = AkoeRule(compose)

    @Test
    fun saveSaysItIsAButton() {
        compose.setContent { SaveBar() }

        akoe.walkScreen().stopFor(hasText("Save")).assertSpeech("Save", "Button")
    }
}
```

Without the dependency the test fails with "Unable to resolve activity for: Intent".

## Activities that need an Intent

`createAndroidComposeRule` starts the activity without extras. To pass an `Intent`, use `createEmptyComposeRule()` and
launch the activity in the test:

```kotlin
import android.content.Intent
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import io.github.chrisvobi.akoe.compose.AkoeRule
import org.junit.Rule
import org.junit.Test

class NoteTalkBackTest {
    @get:Rule
    val akoe = AkoeRule(createEmptyComposeRule())

    @Test
    fun theNoteFromTheIntentIsRead() {
        val intent = Intent(ApplicationProvider.getApplicationContext(), NoteActivity::class.java)
            .putExtra("title", "Shopping list")
        ActivityScenario.launch<NoteActivity>(intent).use {
            akoe.walkScreen().assertReaches(hasText("Shopping list"))
        }
    }
}
```

## Other rules

Rules that prepare the app or the device get a lower `order` than `AkoeRule`, like `seed` above. With Hilt,
`HiltAndroidRule` is `order = 0` and `AkoeRule` is `order = 1`.

**All tests of a run share one app process**, since Akoe does not support Orchestrator. What the app keeps in memory, such
as a singleton with its settings, carries over to the next test even when you replace the stored data. Reset it in such a
rule. If you cannot, run one test class per Gradle call, with
`-Pandroid.testInstrumentationRunnerArguments.class=<class>`.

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

## Library modules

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
    // For createComposeRule(). The version comes from your Compose BOM; without a BOM, add your Compose version.
    debugImplementation("androidx.compose.ui:ui-test-manifest")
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

A library usually has no activity, so write its tests as in
[Composables without an activity](#composables-without-an-activity).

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
| `navigateTo(maxSteps = 100) { stop -> ... }` | Checks the focused stop, then swipes "next" until one fits; returns it, or fails |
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

A walk that covered the whole screen ends `EDGE_THEN_WRAP` or `WRAP`: TalkBack went all the way round and
reached nothing new. TalkBack can still jump over a row, so check the rows that matter with `assertReaches`. The other ends are `LOOP`, `STUCK`, `FOCUS_LOST`,
`OTHER_WINDOW` and `MAX_STEPS`; on those, every assertion except `assertReaches` and `stopFor` fails. `OTHER_WINDOW` is often the
[open keyboard](#back-and-the-keyboard).

A `Stop` has `speech` (the texts TalkBack said, as a list), `node` (the focused node: `text`, `contentDescription`,
`className`, `bounds`, `isClickable`, ...), `says(text, ...)` and `assertSpeech(text, ...)`. `assertSpeech` is an extension
function: import `io.github.chrisvobi.akoe.compose.assertSpeech`.

`AkoeRule(compose, AkoeConfig(...))` changes how long Akoe swipes and waits, for slow devices.

The [README](../README.md#documentation) links to the full API docs.

## Examples

The [sample app's tests](../sample/src/androidTest/kotlin/io/github/chrisvobi/akoe/sample/) show every feature on
real screens:

- [WalkAssertionsTest](../sample/src/androidTest/kotlin/io/github/chrisvobi/akoe/sample/WalkAssertionsTest.kt):
  walk a screen and check what TalkBack reaches, skips and says: labeled, unlabeled and cleared icon buttons, a merged
  card, hidden and decorative content, a disabled button, a dialog.
- [SessionAssertionsTest](../sample/src/androidTest/kotlin/io/github/chrisvobi/akoe/sample/SessionAssertionsTest.kt): step
  through a dialog gesture by gesture, and where focus goes when it closes.
- [AkoeRuleTest](../sample/src/androidTest/kotlin/io/github/chrisvobi/akoe/sample/AkoeRuleTest.kt) and
  [EmptyComposeRuleTest](../sample/src/androidTest/kotlin/io/github/chrisvobi/akoe/sample/EmptyComposeRuleTest.kt): a
  long `LazyColumn` that TalkBack scrolls, with Compose 1.13's `junit4.v2` activity rule and the `junit4` empty rule.
- [CardListTest](../sample/src/androidTest/kotlin/io/github/chrisvobi/akoe/sample/CardListTest.kt): a long list whose cards
  hold their own buttons, under a collapsing top bar.
- [SlowListTest](../sample/src/androidTest/kotlin/io/github/chrisvobi/akoe/sample/SlowListTest.kt): a list whose rows are
  slow to compose, with `NoAnimations`.
- [KeyboardTest](../sample/src/androidTest/kotlin/io/github/chrisvobi/akoe/sample/KeyboardTest.kt): a text field with the
  on-screen keyboard open.

Tests marked `@KnownIssue` show a real accessibility bug and fail on purpose. They are excluded by default; run only
them with `./gradlew :sample:connectedDebugAndroidTest -PknownIssues`. Android Studio's run button applies the same
default filter, so it reports "no tests found" for them.
