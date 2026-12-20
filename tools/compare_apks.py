"""Confirm APK signing changed only the v2/v3 signature block, preserving the application payload."""

from pathlib import Path
import sys
from zipfile import ZipFile


def compare(unsigned, signed):
    originals = list(unsigned.glob("*-unsigned.apk"))
    expected = {p.name.replace("-unsigned.apk", ".apk") for p in originals}
    if len(expected) != 2 or {p.name for p in signed.glob("*.apk")} != expected:
        raise SystemExit("The signed and unsigned artifact sets differ")
    for source in originals:
        target = signed / source.name.replace("-unsigned.apk", ".apk")
        with ZipFile(source) as before, ZipFile(target) as after:
            if sorted(before.namelist()) != sorted(after.namelist()):
                raise SystemExit(f"Entry list changed in {target.name}")
            for entry in before.namelist():
                if before.read(entry) != after.read(entry):
                    raise SystemExit(f"Packaged bytes changed in {target.name} at {entry}")
        print(f"{target.name} matches all unsigned payload entries")


if __name__ == "__main__":
    compare(Path(sys.argv[1]), Path(sys.argv[2]))
