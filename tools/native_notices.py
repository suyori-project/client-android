"""Collect notices from the exact runtime graph for the three shipped Rust targets."""

import json
from pathlib import Path
import subprocess
import sys


def dependencies(target):
    raw = subprocess.check_output([
        "cargo", "metadata", "--format-version=1", "--locked", "--no-default-features",
        "--features", "uniffi", "--filter-platform", target,
    ])
    data = json.loads(raw)
    nodes = {node["id"]: node for node in data["resolve"]["nodes"]}
    pending = [data["resolve"]["root"]]
    picked = set()
    while pending:
        node = pending.pop()
        if node in picked:
            continue
        picked.add(node)
        for edge in nodes[node]["deps"]:
            if any(kind["kind"] is None for kind in edge["dep_kinds"]):
                pending.append(edge["pkg"])
    return {p["id"]: p for p in data["packages"] if p["id"] in picked}


def licenses(package):
    """Include applicable upstream notices. Shared Apache and MPL texts are separate assets."""
    expression = package["license"]
    directory = Path(package["manifest_path"]).parent
    files = []
    if expression in ("MIT", "Unlicense OR MIT", "Zlib"):
        license_file = directory / "LICENSE-MIT"
        files.append(license_file if license_file.is_file() else directory / "LICENSE")
    elif expression == "(MIT OR Apache-2.0) AND Unicode-3.0":
        files.append(directory / "LICENSE-UNICODE")
    elif expression not in (
        "Apache-2.0", "MIT OR Apache-2.0", "Apache-2.0 OR MIT", "MPL-2.0",
        "Apache-2.0 WITH LLVM-exception OR Apache-2.0 OR MIT",
    ):
        raise SystemExit(f"Review the license of {package['name']} before packaging.")
    for file in sorted(directory.iterdir()):
        if file.name.lower() in ("notice", "notice.txt", "notice.md"):
            files.append(file)
    return [file.read_text(encoding="utf-8").strip() for file in files]


def main(output):
    packages = {}
    for target in ("aarch64-linux-android", "armv7-linux-androideabi", "x86_64-linux-android"):
        packages.update(dependencies(target))
    body = [
        "Suyori Android adapter and dependencies",
        "Where offered, the Apache-2.0 option applies. See Apache-2.0.txt and MPL-2.0.txt.",
        "UniFFI source information is in THIRD_PARTY_NOTICES.md.",
    ]
    for p in sorted(packages.values(), key=lambda p: (p["name"], p["version"])):
        body.extend(["", f"{p['name']} {p['version']} ({p['license']})", *licenses(p)])
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_text("\n".join(body) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main(Path(sys.argv[1]))
