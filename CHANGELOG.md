# Changelog

All notable changes to Akoe are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project
adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html). While the version is `0.x`,
minor releases may contain breaking changes; they are always listed under **Changed** or
**Removed** with a migration note.

## [Unreleased]

### Added

- Akoe is published on Maven Central under `io.github.chrisvobi.akoe`: `akoe-core`, `akoe-compose`, the driver APK
  `akoe-driver` (always signed with the same key, so a newer driver installs over an older one) and the Gradle plugin.
  `akoe-compose` raises `espresso-core` to 3.7.0, which Android 16 needs.
- Gradle plugin `io.github.chrisvobi.akoe`: apply it to the app module and it adds `akoe-compose` to the android
  tests, installs the driver APK before they run, lets the app see the driver (`<queries>` in the tested build
  type's manifest) and registers `AkoeRunListener` in the test APK's manifest, so a `listener` runner argument from a
  product flavor or the command line does not replace it. An app that sets no `testInstrumentationRunner` gets
  `AndroidJUnitRunner`, which Akoe needs. The plugin fails the build on any module that is not an Android app
  and for Android Test Orchestrator, which would restart TalkBack for every test. It needs Gradle 8.11 or newer.
- Akoe allows TalkBack's notification and phone permissions for the run, so TalkBack's permission prompts (TalkBack
  12.2 asks for the phone one on every start) never cover the app under test.
- `AkoeRunListener` restores TalkBack, accessibility and text-to-speech settings, and TalkBack's notification and
  phone permissions, when the test run ends. Akoe saves the original settings on the device, so a run after a killed run
  still restores the settings from before the killed run, even one killed while restoring. The Gradle plugin
  registers it; without the plugin, pass the instrumentation argument
  `listener=io.github.chrisvobi.akoe.core.AkoeRunListener`.
- `AkoeEnvironmentError` reports device setup problems (TalkBack or the driver missing, a driver
  APK from another Akoe version, TalkBack not starting, the app not authorized, the driver crashing or restarting
  during the run, the screen off, another app or a system dialog in front of the app) separately from accessibility
  failures. When Android does not start TalkBack again after it crashed, the error says to restart the device.
  A swipe or double tap that a slow device stretched and TalkBack did not act on is reported this way too, with the
  time it took, and so is a TalkBack so far behind that it moves past a stop before Akoe sees it there, or that moves
  focus to another node just before `activate()`.
- Akoe runs on devices with more than one Android user or a work profile, and for tests run as a secondary user.
- `AkoeConfig` sets how long a swipe takes (200 ms), how long TalkBack must stay quiet before a
  step counts as finished (700 ms) and the longest a step waits for focus to move, and then again for TalkBack to
  speak (3 s each). A step ends as soon as TalkBack has said
  the node and its usage hint, and a swipe TalkBack does not react to (its pause at the end of a screen) ends after
  2 s instead of the step timeout, so a slow scroll is not taken for the end of the screen.
- `AkoeRule` runs a Compose test with real TalkBack: wrap the Compose rule (`junit4`, or Compose 1.13's `junit4.v2`)
  with it and declare only `AkoeRule` as the `@get:Rule`. While Akoe waits for TalkBack it advances the Compose test
  clock, so lists TalkBack scrolls keep animating. At the end of each test it closes the on-screen keyboard if the
  test left it open, so TalkBack does not announce it in the next test, or fails with `AkoeEnvironmentError` if it
  stays open.
- `NoAnimations` turns Compose animations off for a test when you pass it to the Compose rule:
  `createAndroidComposeRule<MainActivity>(NoAnimations)`. Use it when TalkBack skips rows of a long list in a test; it
  makes that much rarer. Leave it out when the test is about something that animates.
- `AkoeRule` works next to rules that use `UiAutomation`, such as `GrantPermissionRule`, which turn TalkBack off: give
  them a lower `order`, and it starts TalkBack again before each test. When something turns TalkBack off later in the
  test, the `AkoeEnvironmentError` says so and how to fix it.
- `AkoeRule.walkScreen(maxSteps = 100)` swipes TalkBack's "previous" back to the top of the screen, then "next"
  through it until it wraps, and returns a `ScreenWalk`: every `Stop` (the focused node and what TalkBack said) and
  why the walk ended (`WalkEnd`). A walk goes on when TalkBack comes back to rows it has read, also after a pause or
  a jump to the top of the screen, until it has gone round without reaching a new one. Focus that moves into system UI or
  another app, or that starts in the on-screen keyboard, is an `AkoeEnvironmentError`.
- `ScreenWalk` assertions: `assertReaches`, `assertSkips`, `assertOrder`, `assertStopsSpeak` and
  `stopFor(matcher).assertSpeech(...)`. They chain, never move TalkBack again, and fail with `AkoeAssertionError`.
  `assertSkips`, `assertOrder` and `assertStopsSpeak` fail on a walk that did not cover the whole screen; if it ran
  out of steps, they throw `AkoeEnvironmentError` and ask you to raise `maxSteps`. `assertSkips` also checks nodes that
  scrolled away during the walk, such as a row at the top of a list. `assertSpeech` and `assertStopsSpeak` match
  whole pieces of what TalkBack said (`Stop.says`), so `assertSpeech("Save", "Button")` passes whether a TalkBack
  version says "Save" and "Button" or "Save, Button".
  `assertStopsSpeak` takes one text for every stop of the walk, and says so when the counts differ.
- Printing a `ScreenWalk` shows why the walk ended, what TalkBack said at every stop, with each text in quotes, and the
  stop in another window that ended it, also when the test passes.
- `Stop.says(...)` checks a stop's speech the same way, e.g. `navigateTo { it.says("Cancel") }`.
- `AkoeRule.session { }` drives TalkBack step by step in a `ScreenSession` with `navigateNext()`,
  `navigatePrevious()`, `activate()`, `focusOnTag(tag)` and `currentFocus()`, and returns the block's result.
  `focusOnTag` focuses the node again if TalkBack moves its focus elsewhere while it settles (TalkBack 7 focuses a
  new window's first node), and throws `AkoeEnvironmentError` when no node has the tag, the node does not take
  focus, or TalkBack moves focus away twice.
  When nothing at all follows `activate()` on a node with a click action for the step timeout, TalkBack missed the
  double tap: Akoe double-taps once more, and throws `AkoeEnvironmentError` if that is missed too. It also throws
  when only speech follows, because TalkBack did not click the node. A node without a click action is never tapped
  twice. When focus is no longer where the last swipe or focus check left it, `activate()` throws
  `AkoeEnvironmentError` instead of activating a node the test did not see.
- `ScreenSession` assertions: `assertFocused(matcher)` waits for TalkBack's focus to settle on one node before it
  checks it, and fails if focus keeps moving for the whole step timeout. `navigateTo { stop -> ... }` returns the stop
  TalkBack is on if it matches, or else swipes "next" until one does, `navigation.assertIs(matcher)` checks where a
  gesture left focus, and `walkWindow()` walks the window that has focus, such as a dialog. `navigateTo` and
  `walkWindow` first wait for focus to settle, e.g. into a dialog `activate()` just opened; `navigateTo` also waits for
  TalkBack to speak that node.
- `ScreenWalk.assertStaysInWindow()` fails if TalkBack's focus leaves the walked window, e.g. from a dialog to the
  screen behind it.
- `AkoeRule.matches(stop, matcher)` tells whether a `SemanticsMatcher` matches the Compose node TalkBack focused at a
  `Stop`, or a child that node merges. It works in dialogs, on untagged nodes and on rows that scrolled off-screen
  during the latest session or walk.
- `FocusedNode.composeId` is the Compose semantics node id of the focused node. The driver APK must come from the
  same Akoe release.
- `FocusedNode.isCompose` tells whether Compose created the focused node. When the driver cannot read such a node's
  Compose id, `AkoeRule.matches` throws `AkoeEnvironmentError` instead of reporting no match.
- When a test fails with an Akoe error, `AkoeRule` saves every TalkBack step of the test as JSON and the message gives
  the TalkBack version, the API level and where the file is. The file name is at most 60 characters, so that Gradle can
  copy it on Windows, where long paths fail. Under Gradle's `connectedAndroidTest` it lands in the
  module's `build/outputs/connected_android_test_additional_output/`; otherwise, or when that folder cannot be written,
  it stays in the app's files dir and the message gives the `adb` command that pulls it.
- `ScreenSession` failures list the last TalkBack steps and name a focused button by its Compose text, or a node
  without a name by what TalkBack last said on it. Setup errors that depend on the device name the TalkBack version
  and API level.
- When `assertReaches` or `assertOrder` fails, the message adds a likely cause guessed from the Compose semantics, such
  as a clickable node with no label or a parent that clears its semantics. When TalkBack jumped over several rows of a
  list, it points to `NoAnimations`. It is labelled as a guess, not
  TalkBack's own reasoning.
- `FocusedNode.isKeyboard` tells whether the node is in the on-screen keyboard. The driver APK must come from the same
  Akoe release. Focus in the keyboard counts as part of the app: `navigateNext`, `navigatePrevious` and `navigateTo`
  follow it there, and `assertFocused` fails with `AkoeAssertionError` saying focus is in the keyboard.
- `FocusedNode.isClickable` tells whether the focused node has a click action. The driver APK must come from the same
  Akoe release.

[Unreleased]: https://github.com/chrisvobi/akoe/commits/main
