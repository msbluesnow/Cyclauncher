---
name: release
description: Prepare or audit a Cyclauncher version bump, F-Droid changelog, GitHub Release or signed APK publication. Use for publishing only when the user requests publication.
---

Follow [RELEASE.md](../../../RELEASE.md) from the repository root. Identify the last published tag, the intended release commit and the version pair. Distinguish a local rehearsal from publication.

- Derive the short English Fastlane entry and detailed GitHub notes from the same commit range. Check the current version with `python3 scripts/check_release.py` and inspect the built APK as described in the guide.
- Report the version, tag, change count or scope, changelog length, test evidence, signature verification status and remaining manual checks.
- Pushing a version tag triggers publication. Leave preparation local unless publication is authorized. If a run fails, check the tag, workflow, existing release and assets before retrying. Never move a published tag or silently replace a signed asset.
