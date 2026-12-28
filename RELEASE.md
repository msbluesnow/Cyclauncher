# Cyclauncher release guide

The maintainer prepares a release on local `main`. **Pushing a version tag publishes an APK.** Preparing a version, creating a local commit and publishing are separate operations. Stop after local preparation unless the user has authorized publication.

## 1. Select the release

- Inspect the working trees, branches and history. Compare the last [published release](https://github.com/msbluesnow/Cyclauncher/releases) and its tag with `main`. Review merged work and both sides of any divergence. Include fixes, contributors and known limitations from that range only.
- Select an unused version such as `vX.Y.Z` and increase the integer build number above all published builds. Set `versionName` including the leading `v` and `versionCode` in [app/build.gradle.kts](app/build.gradle.kts). The Git tag must exactly match `versionName`. Keep the application ID `dev.msbs.cyclauncher` and the release signing identity.
- Update the release summary, version, build and links in [README.md](README.md), [CONTRIBUTING.md](CONTRIBUTING.md) and [docs/index.html](docs/index.html). Review [docs/privacy-policy.html](docs/privacy-policy.html) for the actual data practices, effective date and version. Verify any download links, sizes and screenshots against the finished build.

## 2. Write two sets of notes

**F-Droid** reads the root [Fastlane metadata](fastlane/metadata/android). Add `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt`. The historical copy under `app/src/main/fastlane/` is not the release source. Use UTF-8 plain English, a one-line summary and short hyphen bullets. Count spaces and line breaks, including the final newline. Keep each entry within [500 characters](https://f-droid.org/en/docs/All_About_Descriptions_Graphics_and_Screenshots/). Apply the same limit to translations for this build. Leave historical entries untouched.

**GitHub** gets a separate English Markdown description. Use the title `Cyclauncher vX.Y.Z`, a short overview with the build number, grouped changes since the previous version, relevant issue or PR links, credits and any migration notes. See [v1.3.0](https://github.com/msbluesnow/Cyclauncher/releases/tag/v1.3.0) for an example. The 500-character cap applies only to Fastlane. Save a working draft locally in the ignored `release_notes.md`. The workflow generates GitHub notes automatically and does not upload that draft.

## 3. Verify and commit locally

Use a clean checkout of the intended source, with the Gradle wrapper, JDK 21, the Android SDK specified by `compileSdk` and Python 3. Keep local debug overrides out of release tests. Set the shell variable `TAG` to the chosen version including its leading `v`. The examples use Bash.

```sh
python3 -B -m unittest discover -s scripts
python3 scripts/check_release.py --tag "$TAG"
bash gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug --continue
bash gradlew clean assembleRelease --no-daemon --no-build-cache
python3 scripts/check_release.py --tag "$TAG" --apk app/build/outputs/apk/release/*.apk
git diff --check
```

The checker reads Gradle, verifies the current build's English entry and any translations, and checks the supplied APK name and Gradle output metadata. It does not sign the APK. Confirm every registered [contract test](app/build.gradle.kts) reports PASSED. Check [device coverage](.agents/skills/testing/SKILL.md), including upgrade behavior and applicable UI changes, and record any gaps before release.

Stage only the reviewed release files. Review `git diff --cached` and `git diff --cached --check`. Commit with the established format `chore(release): bump version to X.Y.Z (N)`. Record the exact commit ID. A local unsigned APK is suitable for build verification only.

## 4. Publish only when authorized

1. Recheck the intended GitHub repository, target branch, release commit, tag availability and signing configuration. Local `main` and upstream `master` can have different names. Confirm the remote branch can advance without force and that the reviewed release commit is the one being delivered. Respect any required PR review.
2. Publish the reviewed commit to the agreed branch. Confirm the remote contains it and the checks pass. Create an annotated tag on that exact commit with `git tag -a "$TAG" "$RELEASE_COMMIT" -m "Release $TAG"`, where `RELEASE_COMMIT` is the verified commit ID. Check `git rev-parse "$TAG^{commit}"`. Push only the intended tag with `git push origin "refs/tags/$TAG"`.
3. Monitor [Release & Reproducible Build](.github/workflows/release.yml). It checks out the tag, validates the changelog and version, builds, signs and verifies a single `Cyclauncher-<versionCode>.apk`, and publishes it to GitHub. Signing material belongs in GitHub Actions secrets. Never paste it into release notes, logs or a commit.
4. Verify the published tag, title and APK. Download the asset and check it with [apksigner](https://developer.android.com/tools/apksigner) against the trusted signing certificate from the previous release. Apply the reviewed Markdown to the existing GitHub Release. Confirm that the download URL matches `https://github.com/msbluesnow/Cyclauncher/releases/download/<tag>/Cyclauncher-<versionCode>.apk`.
5. If a run fails, inspect the run and existing assets first. Manual dispatch requires an existing tag. Do not retag an existing release or silently replace a published APK. Fix source problems in a new revision and use a fresh version for a replacement release.

## 5. Follow F-Droid separately

[F-Droid metadata](https://gitlab.com/fdroid/fdroiddata/-/blob/master/metadata/dev.msbs.cyclauncher.yml) tracks tags and points to the GitHub APK for reproducible builds. Keep the tag, APK filename, sources and signing identity consistent. Preserve FOSS dependencies and the disabled APK dependency metadata.

Run `python3 scripts/fdroid_status.py` for a read-only status check. The [hourly workflow](.github/workflows/fdroid-check.yml) monitors the build and publication process. Confirm the version on the [F-Droid listing](https://f-droid.org/packages/dev.msbs.cyclauncher/) before announcing its availability there. Report GitHub and F-Droid status separately.
