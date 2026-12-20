import os
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch
from zipfile import ZipFile

from compare_apks import compare
from sign_release import sign, stage


class ReleaseChecks(unittest.TestCase):
    def test_signing_rejects_non_release_events_before_accessing_inputs(self):
        events = [
            ("pull_request", "refs/tags/v0.1.0"),
            ("push", "refs/heads/main"),
            ("push", "refs/tags/v0.1.1"),
            ("push", "refs/tags/v0.1.0-rc.1"),
        ]
        for event, ref in events:
            with self.subTest(event=event, ref=ref):
                with patch.dict(os.environ, GITHUB_EVENT_NAME=event, GITHUB_REF=ref):
                    with self.assertRaisesRegex(SystemExit, "numeric release tag"):
                        sign("0.1.0", Path("unsigned"), Path("signed"))

    def test_missing_or_malformed_signing_inputs_fail_closed(self):
        with TemporaryDirectory() as temp:
            with self.assertRaisesRegex(SystemExit, "Missing signing secret"):
                stage(Path(temp), {})
            with self.assertRaisesRegex(SystemExit, "Invalid Android keystore encoding"):
                stage(Path(temp), {"ANDROID_KEYSTORE_BASE64": "!"})

    def test_signing_cannot_substitute_application_bytes(self):
        with TemporaryDirectory() as temp:
            before = Path(temp) / "before"
            after = Path(temp) / "after"
            before.mkdir()
            after.mkdir()
            for variant in ("arm64-v8a", "universal"):
                with ZipFile(before / f"{variant}-unsigned.apk", "w") as source:
                    source.writestr("classes.dex", b"source")
                with ZipFile(after / f"{variant}.apk", "w") as target:
                    target.writestr("classes.dex", b"changed")
            with self.assertRaisesRegex(SystemExit, "Packaged bytes changed"):
                compare(before, after)


if __name__ == "__main__":
    unittest.main()
