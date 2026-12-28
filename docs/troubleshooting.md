# Troubleshooting

[Setup errors](#setup-errors) · [When a test fails](#when-a-test-fails) · [Known limits](#known-limits)

## Setup errors

| Error | Cause and fix |
| --- | --- |
| "Could not resolve androidx.concurrent:concurrent-futures" | Your app uses an older version than the test libraries need, and Android requires the same one in both. Add `debugImplementation("androidx.concurrent:concurrent-futures:1.2.0")` to the app. |
| The same for another library, e.g. "Cannot find a version of 'com.google.errorprone:error_prone_annotations'" | The same fix, with the library and the higher version the error names: `debugImplementation("com.google.errorprone:error_prone_annotations:2.30.0")`. |
| "Only a single call to `runTest` can be performed during one test" | The Compose rule has `@get:Rule` too. Only `AkoeRule` gets it. |
| "Unable to resolve activity for: Intent" | `createComposeRule()` needs the `ui-test-manifest` dependency, see [Composables without an activity](writing-tests.md#composables-without-an-activity). |
| "TalkBack did not turn on touch exploration" on every test | On TalkBack 7.2, TalkBack has crashed, see [Supported devices](devices.md). Restart the emulator. |

## When a test fails

An Akoe failure says what was expected, where TalkBack's focus went and what it said, and which TalkBack
version and API level ran the test. `AkoeRule` also saves every TalkBack step of the failed test as JSON, and the
message ends with where it is. **Only Akoe's own errors save this file**: when your JUnit assertion on `walk.stops` fails,
there is none, so put the walk in its message: `assertTrue("$walk", ...)`.

With `./gradlew connectedAndroidTest` the file lands in
`<module>/build/outputs/connected_android_test_additional_output/<variant>/connected/<device>/akoe/`. When `assertReaches` fails, the message also
guesses a likely cause from the Compose semantics (for example a clickable node with no label), or says that TalkBack
jumped over several rows of a list, see [Long lists](writing-tests.md#long-lists); it is a heuristic, not TalkBack's own
reasoning.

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
- **TalkBack can skip rows of a long list after it scrolls**, for example from row 8 to row 17. The Compose test rule makes
  this more likely, because the scroll takes longer under it. Turn animations off for that test, see
  [Long lists](writing-tests.md#long-lists).
- **TalkBack leaves out what it cannot show.** When a row is cut off at the edge of a list or covered by a floating bar, it
  reads the row without the hidden text and skips a button that is off the screen. It does so without Akoe too, so users
  miss it as well.
- A walk reads what a user hears by swiping. Akoe has no calls for TalkBack's menus, custom actions, two-finger scrolling
  or double-tap-and-hold, so it cannot test long-press features.
- Speech is checked in English only.
