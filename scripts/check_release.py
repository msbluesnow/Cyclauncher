#!/usr/bin/env python3
"""Check the current Cyclauncher release without touching Git or the network."""

import argparse
import json
from pathlib import Path
import re


ROOT = Path(__file__).resolve().parents[1]
CHANGELOG_LIMIT = 500


def check_release(root, tag=None, apk=None):
    gradle = (root / "app/build.gradle.kts").read_text(encoding="utf-8")
    names = re.findall(r'^\s*versionName\s*=\s*"([^"]+)"\s*$', gradle, re.MULTILINE)
    codes = re.findall(r"^\s*versionCode\s*=\s*([1-9]\d*)\s*$", gradle, re.MULTILINE)
    if len(names) != 1 or len(codes) != 1:
        raise ValueError("Expected one literal versionName and versionCode in app/build.gradle.kts")
    name, code = names[0], int(codes[0])
    if not re.fullmatch(r"v\d+\.\d+\.\d+(?:-[A-Za-z0-9.-]+)?", name):
        raise ValueError(f"Unexpected versionName {name!r}")
    if tag is not None and tag != name:
        raise ValueError(f"Tag {tag!r} must match versionName {name!r}")

    metadata = root / "fastlane/metadata/android"
    notes = sorted(metadata.glob(f"*/changelogs/{code}.txt"))
    required = metadata / f"en-US/changelogs/{code}.txt"
    if required not in notes:
        raise ValueError(f"Missing {required.relative_to(root)}")
    for path in notes:
        text = path.read_text(encoding="utf-8")
        if not text.strip() or len(text) > CHANGELOG_LIMIT:
            raise ValueError(f"{path.relative_to(root)} needs 1–{CHANGELOG_LIMIT} characters, got {len(text)}")
        print(f"{path.relative_to(root)} ({len(text)}/{CHANGELOG_LIMIT})")

    if apk is not None:
        filename = f"Cyclauncher-{code}.apk"
        if apk.name != filename or not apk.is_file() or not apk.stat().st_size:
            raise ValueError(f"Expected a non-empty {filename}")
        output = json.loads((apk.parent / "output-metadata.json").read_text(encoding="utf-8"))
        if output["applicationId"] != "dev.msbs.cyclauncher" or output["variantName"] != "release":
            raise ValueError("Expected a Cyclauncher release build")
        element, = output["elements"]
        if (element["versionName"], element["versionCode"], element["outputFile"]) != (name, code, filename):
            raise ValueError("Release output metadata does not match Gradle or APK name")

    print(f"Checked {name} (build {code})")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--tag", help="Existing or proposed release tag")
    parser.add_argument("--apk", type=Path, help="Release APK beside Gradle output-metadata.json")
    args = parser.parse_args()
    try:
        check_release(ROOT, args.tag, args.apk)
    except (OSError, ValueError, KeyError, TypeError) as error:
        parser.exit(1, f"Release check failed: {error}\n")
