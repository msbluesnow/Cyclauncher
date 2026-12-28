---
name: development
description: Implement Cyclauncher changes to launcher behavior, state, Android integration, backups or translations. Use the design skill for visual decisions and the testing skill for verification.
---

Read [CONTRIBUTING.md](../../../CONTRIBUTING.md#-development-guidelines) and the affected code. Trace the action from the Compose control through LauncherViewModel to its owner before changing it.

- Keep app, profile and shortcut identities distinct. Recheck profile availability when asynchronous work completes. Preserve access to Home before unlock and defer credential-protected reads until unlock.
- For a persistent setting, check its default, state flow, preference type and restore path together. Add portable keys to BackupSettings, exclude device-local state, and cover old backups and invalid inputs in BackupSettingsTest.
- Keep icon loading off synchronous UI paths. Check invalidation on package changes and unlock before adding caches.
- Put user-visible text in resources. Update the default English strings plus de, es, hi, ja, ru and zh, preserving formatting arguments. Reuse shared text for the same message in multiple places.
- Keep dependencies compatible with F-Droid, R8 and the project's SDK levels. Use the Gradle files for current versions. Keep release identifiers and signing configuration out of unrelated changes.
