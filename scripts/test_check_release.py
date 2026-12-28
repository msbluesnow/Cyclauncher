"""Offline release checks. Run with python3 -B -m unittest discover -s scripts."""

import json
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest

from check_release import check_release


class ReleaseChecks(unittest.TestCase):
    def setUp(self):
        temp = TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)
        (self.root / "app").mkdir()
        (self.root / "app/build.gradle.kts").write_text(
            'versionCode = 32\nversionName = "v1.4.0"\n', encoding="utf-8"
        )
        self.notes = self.root / "fastlane/metadata/android/en-US/changelogs/32.txt"
        self.notes.parent.mkdir(parents=True)
        self.notes.write_text("Launcher fixes\n", encoding="utf-8")

    def test_limit_counts_characters_and_newlines_for_each_locale(self):
        translated = self.root / "fastlane/metadata/android/ru-RU/changelogs/32.txt"
        translated.parent.mkdir(parents=True)
        translated.write_text("я" * 499 + "\n", encoding="utf-8")
        check_release(self.root, "v1.4.0")
        translated.write_text("я" * 500 + "\n", encoding="utf-8")
        with self.assertRaisesRegex(ValueError, "501"):
            check_release(self.root)

    def test_requires_matching_tag_and_current_english_notes(self):
        with self.assertRaisesRegex(ValueError, "versionName"):
            check_release(self.root, "v1.3.0")
        self.notes.write_text("  \n", encoding="utf-8")
        with self.assertRaisesRegex(ValueError, "characters"):
            check_release(self.root)
        self.notes.rename(self.notes.with_name("31.txt"))
        with self.assertRaisesRegex(ValueError, "Missing"):
            check_release(self.root)

    def test_rejects_stale_or_debug_builds(self):
        apk = self.root / "Cyclauncher-32.apk"
        apk.write_bytes(b"fixture")
        output = self.root / "output-metadata.json"
        element = {"versionName": "v1.4.0", "versionCode": 32, "outputFile": apk.name}
        metadata = {"applicationId": "dev.msbs.cyclauncher", "variantName": "release", "elements": [element]}
        output.write_text(json.dumps(metadata), encoding="utf-8")
        check_release(self.root, apk=apk)
        for override in ({"variantName": "debug"}, {"elements": [dict(element, versionCode=31)]}):
            output.write_text(json.dumps({**metadata, **override}), encoding="utf-8")
            with self.assertRaises(ValueError):
                check_release(self.root, apk=apk)
