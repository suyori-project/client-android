"""Stage the signing material for one trusted tag, then compare the payload with the checked build."""

import base64
import binascii
import os
from pathlib import Path
import re
import subprocess
import sys
from tempfile import TemporaryDirectory

from compare_apks import compare


SECRETS = {
    "ANDROID_KEYSTORE_BASE64": "release.jks",
    "ANDROID_KEYSTORE_PASSWORD": "store-password",
    "ANDROID_KEY_ALIAS": "alias",
    "ANDROID_KEY_PASSWORD": "key-password",
}


def stage(directory, values):
    for name, filename in SECRETS.items():
        value = values.pop(name, "")
        if not value:
            raise SystemExit(f"Missing signing secret {name}")
        if filename == "release.jks":
            try:
                data = base64.b64decode("".join(value.split()), validate=True)
            except binascii.Error:
                raise SystemExit("Invalid Android keystore encoding") from None
        else:
            data = value.encode("utf-8")
        (directory / filename).write_bytes(data)


def package(version, unsigned, output, values):
    os.umask(0o077)
    with TemporaryDirectory(dir=os.environ.get("RUNNER_TEMP")) as location:
        # Remove all signing inputs from the environment before running any child process.
        stage(Path(location), values)
        subprocess.run(["scripts/package-apks", version, output, location], check=True)
    compare(unsigned, output)


def sign(version, unsigned, output):
    if (
        os.environ.get("GITHUB_EVENT_NAME") != "push"
        or os.environ.get("GITHUB_REF") != f"refs/tags/v{version}"
        or not re.fullmatch(r"[0-9]{1,3}(?:\.[0-9]{1,3}){2}", version)
    ):
        raise SystemExit("Expected a matching numeric release tag")
    package(version, unsigned, output, os.environ)


if __name__ == "__main__":
    sign(sys.argv[1], Path(sys.argv[2]), Path(sys.argv[3]))
