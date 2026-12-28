---
name: testing
description: Verify Cyclauncher builds, Kotlin contract tests, Android lint results and launcher regressions. Use for test planning, pre-release checks or reviewing a fix.
---

Run from the checkout being verified. Use the Gradle wrapper with the project's daemon JDK. On Windows use gradlew.bat.

```sh
bash gradlew :app:testDebugUnitTest :app:assembleDebug
bash gradlew :app:lintDebug :app:assembleRelease --continue
git diff --check
git diff --cached --check
```

Select checks appropriate to the change. Before release also follow [RELEASE.md](../../../RELEASE.md).

- Check the contractTests list in app/build.gradle.kts against the PASSED lines. Missing classes can be skipped. Register new main-based tests and confirm that they ran.
- Separate a pre-existing warning from a regression with a baseline when necessary. Report failures, skipped checks and their impact.
- Before installing, verify the built APK's application ID. Stock debug may share the production ID. Local debug suffixes and helper commands may be absent on another machine. Preserve the installed launcher, data and Home selection.
- Follow [the PR checklist](../../../.github/pull_request_template.md) for physical-device coverage. For startup and profiles check reboot, unlock, profile availability and widget state. For import changes check old exports, malformed data and round trips.
