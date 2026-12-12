# Contribute to Тихо

Start with the [backlog](docs/BACKLOG.md). Reproduce a problem on the latest
release, then open a bug form with app and Android versions, window size,
fictional inputs, exact steps, expected result and actual result. For a larger
change, open a feature request first. Agree on scope, privacy impact and a
testable outcome with a maintainer before implementing it.

Never post real medical records, sensitive logs, personal screenshots or API
keys. Report vulnerabilities [privately](SECURITY.md).

1. Fork, branch from main and install JDK 17 and Android SDK 37.0 (Build Tools 36.0.0). Set ANDROID_HOME.
2. Run `bash gradlew --no-daemon assembleDebug lintDebug assembleRelease` as in CI.
   On Windows use gradlew.bat. Install with `bash gradlew installDebug` on a
   disposable emulator. Keep your personal installation on another device.
3. Reproduce the issue before the fix. Exercise the entire changed workflow
   afterward, including cancellation, offline operation and restart. Use the
   [acceptance checklist](docs/ANDROID17.md) and record the commit, commands,
   expected and observed behavior. Include phone and expanded screenshots for UI.
4. Send a small PR with one purpose, linked issue, verification evidence and
   explicit permission and privacy impact. Changes to behavior, permissions,
   build commands or release steps must update the relevant docs in the same PR.

Wait for human review. CI has read-only repository access and does not publish.
