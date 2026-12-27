# Supported devices

Checked by running the sample suite on Google Play emulator images:

| Android | TalkBack | Sample suite | Differences |
| --- | --- | --- | --- |
| 16 (API 36) | 16.0 | 37/37 | — (the version the suite is written for) |
| 14 (API 34) | 12.2 | 29/29, 8 skipped | Speech grouping; keyboard; long lists |
| 11 (API 30) | 12.2 | 29/29, 8 skipped | Speech grouping; keyboard; long lists |
| 9 (API 28) | 7.2 | 29/29, 8 skipped | Speech grouping; keyboard; long lists |
| 8.0 (API 26) | 7.2 | 29/29, 8 skipped, when TalkBack does not crash | Speech grouping; keyboard; long lists; crash, see below |

The sample suite is written for TalkBack 16. On older TalkBack it skips the eight tests that expect TalkBack 16's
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
  between tests when another rule uses `UiAutomation`, see [Other rules](writing-tests.md#other-rules). Android then does not start it again until the device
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
