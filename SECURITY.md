# Security policy

## Reporting a vulnerability

Please **do not** report security issues in public issues, discussions or pull requests.

Report them privately through GitHub's
[private vulnerability reporting](https://github.com/chrisvobi/audroid/security/advisories/new)
(repository **Security** tab → **Report a vulnerability**). Include what you found, how to
reproduce it, and the affected Audroid version.

You can expect an acknowledgement within 7 days. Once the issue is confirmed, a fix is prepared
privately and released with a changelog entry under **Security**; reporters are credited unless
they prefer otherwise.

## Scope

Audroid is a **testing** library meant for test devices and emulators. Areas where security
issues are most likely and most relevant:

- The **driver APK**: an accessibility service with a control channel. Only the app under test,
  authorized at the start of a run through a channel restricted to the device shell, may use it.
  Anything that lets another app authorize itself, drive gestures, or read the event journal or
  captured speech is a vulnerability.
- Device settings that Audroid changes during a run (enabled accessibility services, default TTS
  engine) not being restored.

Do not install the Audroid driver on a personal device you use day to day.

## Supported versions

Only the latest release receives security fixes while Audroid is in `0.x`.
