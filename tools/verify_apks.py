"""Verify the final packages before making any release artifact available."""

import argparse
import hashlib
import os
from pathlib import Path
import re
import shutil
import struct
import subprocess
import xml.etree.ElementTree as ET
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
SDK = Path(os.environ["ANDROID_HOME"])
TOOLS = SDK / "build-tools/35.0.0"
ANALYZER = SDK / "cmdline-tools/latest/bin/apkanalyzer"
BUILD = ROOT / "app/build"
APKS = BUILD / "outputs/apk/release"
MAPPING = BUILD / "outputs/mapping/release/mapping.txt"
ARCHITECTURES = {"arm64-v8a": 183, "armeabi-v7a": 40, "x86_64": 62}
LIBRARIES = {"libsuyori_client_core.so", "libjnidispatch.so", "libandroidx.graphics.path.so"}
ANDROID = "{http://schemas.android.com/apk/res/android}"


def require(condition, message):
    if not condition:
        raise SystemExit(message)


def sha256(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def check_signature(apk, certificate):
    result = subprocess.run(
        [TOOLS / "apksigner", "verify", "--verbose", "--print-certs", apk],
        stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, check=False,
    )
    if certificate is None:
        require(result.returncode != 0 and "Missing META-INF/MANIFEST.MF" in result.stdout,
                "Expected an unsigned release APK")
        require(b"APK Sig Block 42" not in apk.read_bytes(), "Unexpected APK signing block")
        return
    require(result.returncode == 0, "APK signature verification failed")
    for version in ("v2", "v3"):
        require(re.search(rf"Verified using {version} scheme .*: true", result.stdout),
                f"APK needs a valid {version} signature")
    expected = certificate.read_text(encoding="utf-8").strip().replace(":", "").lower()
    require(re.fullmatch("[a-f0-9]{64}", expected), "Invalid signing certificate fingerprint")
    signers = re.findall(r"Signer #\d+ certificate SHA-256 digest: ([a-fA-F0-9]+)", result.stdout)
    require([s.lower() for s in signers] == [expected], "APK signer does not match the pinned certificate")


def check_application(apk, version):
    manifest = ET.fromstring(subprocess.check_output([ANALYZER, "manifest", "print", apk]))
    require(manifest.get("package") == "io.suyori.android", "Unexpected application ID")
    require(manifest.get(ANDROID + "versionName") == version, "Unexpected version name")
    major, minor, patch = map(int, version.split("."))
    code = major * 1_000_000 + minor * 1000 + patch
    require(manifest.get(ANDROID + "versionCode") == str(code), "Unexpected version code")
    application = manifest.find("application")
    require(application.get(ANDROID + "debuggable", "false") == "false", "Debug APK")
    require(application.get(ANDROID + "usesCleartextTraffic") == "false", "Release permits cleartext traffic")
    require(ANDROID + "networkSecurityConfig" not in application.attrib, "Test networking configuration")
    launchers = {c.get(ANDROID + "name") for c in application.findall(".//category")}
    for category in ("LAUNCHER", "LEANBACK_LAUNCHER"):
        require("android.intent.category." + category in launchers, "Missing phone or TV launcher")

    classes = subprocess.check_output([
        ANALYZER, "dex", "packages", "--defined-only", "--proguard-mappings", MAPPING, apk,
    ], text=True)
    defined = {line.split()[-1] for line in classes.splitlines() if line.startswith("C d ")}
    for name in (
        "androidx.media3.exoplayer.ExoPlayerImpl", "androidx.media3.ui.PlayerView",
        "androidx.media3.ui.SubtitleView", "org.suyori.client.core.OfflineQueue",
        "io.suyori.android.MainActivity",
    ):
        require(name in defined, f"Missing release class {name}")


def check_elf(abi, data):
    # Validate ABI, shared object type and PT_LOAD alignment, including compressed libraries.
    require(data.startswith(b"\x7fELF") and data[5] == 1, "Expected little-endian ELF")
    require(struct.unpack_from("<HH", data, 16) == (3, ARCHITECTURES[abi]), f"Wrong ELF ABI for {abi}")
    wide = data[4] == 2
    require(wide == (abi != "armeabi-v7a"), f"Wrong ELF width for {abi}")
    offset = struct.unpack_from("<Q" if wide else "<I", data, 32 if wide else 28)[0]
    size, count = struct.unpack_from("<HH", data, 54 if wide else 42)
    aligned = []
    for i in range(count):
        start = offset + i * size
        if struct.unpack_from("<I", data, start)[0] == 1:
            aligned.append(struct.unpack_from("<Q" if wide else "<I", data, start + (48 if wide else 28))[0])
    require(aligned and min(aligned) >= 16384, f"ELF load segments for {abi} require 16 KiB alignment")


def check_archive(apk, abis):
    subprocess.run(["unzip", "-tqq", apk], check=True)
    subprocess.run([TOOLS / "zipalign", "-c", "-P", "16", "4", apk], check=True)
    with ZipFile(apk) as archive:
        names = set(archive.namelist())
        require(len(names) == len(archive.infolist()), "Duplicate APK entries")
        expected = {f"lib/{abi}/{name}" for abi in abis for name in LIBRARIES}
        actual = {n for n in names if n.endswith(".so")}
        require(actual == expected, "Missing or unaudited native libraries")
        for name in expected:
            _, abi, library = name.split("/")
            binary = archive.read(name)
            check_elf(abi, binary)
            if library == "libsuyori_client_core.so":
                original = BUILD / "generated/jniLibs" / abi / library
                require(binary == original.read_bytes(), f"Unexpected native core for {abi}")

        sources = {
            "LICENSE": ROOT / "LICENSE",
            "THIRD_PARTY_NOTICES.md": ROOT / "THIRD_PARTY_NOTICES.md",
            "client-core.rev": ROOT / "gradle/client-core.rev",
            "licenses/Rust.txt": BUILD / "generated/native-notices/Rust.txt",
        }
        for notice in ("Apache-2.0", "MPL-2.0", "JNA", "libffi"):
            sources[f"licenses/{notice}.txt"] = ROOT / "licenses" / f"{notice}.txt"
        for name, path in sources.items():
            require(archive.read(f"assets/{name}") == path.read_bytes(), f"Notice mismatch for {name}")
        require(all(n in archive.read("assets/licenses/Rust.txt") for n in (b"uniffi ", b"suyori-client-core ")),
                "Missing native dependency notices")
        require(not any(n.endswith((".keystore", ".jks", ".crt", ".mp4", ".p12")) for n in names),
                "Unexpected key material or test data")


def verify(options):
    output = options.output.resolve()
    output.mkdir(parents=True, exist_ok=True)
    require(not any(output.iterdir()), "Use an empty artifact directory")
    suffix = "" if options.certificate else "-unsigned"
    packages = {"arm64-v8a": ["arm64-v8a"], "universal": list(ARCHITECTURES)}
    expected = {f"app-{abi}-release{suffix}.apk" for abi in packages}
    require({p.name for p in APKS.glob("*.apk")} == expected, "Expected only the arm64 and universal APKs")
    rows = []
    for variant, abis in packages.items():
        source = APKS / f"app-{variant}-release{suffix}.apk"
        check_signature(source, options.certificate)
        check_archive(source, abis)
        check_application(source, options.version)
        name = f"suyori-android-{options.version}-{variant}{suffix}.apk"
        destination = output / name
        shutil.copyfile(source, destination)
        rows.append(f"{sha256(destination)}  {name}\n")
    (output / "SHA256SUMS").write_text("".join(rows), encoding="utf-8")
    subprocess.run(["sha256sum", "--check", "--strict", "SHA256SUMS"], cwd=output, check=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("version")
    parser.add_argument("output", type=Path)
    parser.add_argument("--certificate", type=Path)
    verify(parser.parse_args())
