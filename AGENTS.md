# Cyclauncher agent instructions

## Working tree and scope

- Make maintainer changes and commits on local `master`. Check `git worktree list`, `git branch -vv` and `git status --short --branch -uall` before editing. A second checkout can have different uncommitted changes.
- If `master` is checked out elsewhere, work in that checkout when available. On a new clone verify the source and history of `master` before editing. Never reset a divergent branch to make it match.
- Keep commits local until the user authorizes a push. Pushing a version tag to GitHub starts publication and needs explicit release authorization. Contributor PRs target `master` as described in [CONTRIBUTING.md](CONTRIBUTING.md).
- Preserve unrelated edits, including executable bits and debug package overrides. Stage explicit paths or individual hunks. Check `git diff --cached --check` and `git diff --cached --stat`. Use the conventional prefixes in the contributor guide and report commit IDs and remaining changes.
- Run as a regular user. Keep credentials, signing files, local paths, IDE settings, build output, device identifiers and private automation out of Git and logs. A local checkout may give debug and release the same package ID. Verify the built ID before a device install. Preserve the user's data and default Home app.

## Product direction

- For product planning or changes to customization, gestures, layout editing or recovery, read the [project vision](docs/vision/README.md). Verify current behavior in the code and scope work to the requested change. The prototype is a proposal with no target release.
- For customization changes, check what happens to existing setups, how users opt in and how they can recover access to apps, Search and Settings. Keep everyday use independent of an account, network access or AI.
- Write the [manifesto](docs/vision/MANIFESTO.md) in English in the solo author's first-person voice. Use examples to illustrate the project's philosophy. Keep implementation steps, version numbers and deadlines out of the manifesto. Put prototype details and open questions in the vision document.

## Project guides

Read only the guides relevant to the task. Paths below are relative to the repository, so the same instructions work after a clone.

| Task | Guide |
| --- | --- |
| Kotlin, Compose, MVVM, settings, backups, Android integration and translations | [Development](.agents/skills/development/SKILL.md) |
| Wallpaper, capsules, dialogs, gestures and accessibility | [Design](.agents/skills/design/SKILL.md) |
| Contract tests, lint, builds and physical devices | [Testing](.agents/skills/testing/SKILL.md) |
| Versioning, F-Droid, GitHub and signing | [Release skill](.agents/skills/release/SKILL.md) and [release guide](RELEASE.md) |

Use the checked-in Gradle configuration for SDK and toolchain versions. Follow the [architecture and design guidelines](CONTRIBUTING.md) and [PR checklist](.github/pull_request_template.md). For UI changes report physical-device coverage explicitly. Never claim a device test based on a successful build.

Keep these rules, the release guide and the four shared skills versioned together. Personal overrides and drafts stay outside the tracked files. When adding a shared skill, update the allowlist in `.gitignore` and the table above.
