#!/usr/bin/env python3
"""Fetch pinned upstream engines and verify the bundled signed Psiphon entries."""
import base64
import hashlib
import json
from pathlib import Path
import shutil
import subprocess
import tarfile
import tempfile
import urllib.request
import zlib

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "app/vendor"
AETHER_ABIS = {
    "arm64-v8a": "arm64",
    "armeabi-v7a": "armv7",
    "x86_64": "x86_64",
}
SOURCES = {
    "aether-android-arm64.tar.gz": (
        "https://github.com/CluvexStudio/Aether/releases/download/v2.4.0/aether-android-arm64.tar.gz",
        "02f1a1d673cf2f3e5592c90ce7ef4d6f03e218d41a333bdd175e0da92ce2073c",
    ),
    "aether-android-armv7.tar.gz": (
        "https://github.com/CluvexStudio/Aether/releases/download/v2.4.0/aether-android-armv7.tar.gz",
        "13a170d175eab5a64d69c6fa3c174430754f01171d616a00eba0b3598315da1d",
    ),
    "aether-android-x86_64.tar.gz": (
        "https://github.com/CluvexStudio/Aether/releases/download/v2.4.0/aether-android-x86_64.tar.gz",
        "b8d18baf6b1efe120d04109f819d08ca822c1fafeb3d61297b0e035cf095ae07",
    ),
    "hev-socks5-tunnel.aar": (
        "https://github.com/heiher/hev-socks5-tunnel/releases/download/2.20.0/hev-socks5-tunnel.aar",
        "ae8a2e96b80b4eccccd037805a4bb4a278090c89dbcae8bc6fcb7634e9a255b9",
    ),
}


def fetch(name, directory):
    url, checksum = SOURCES[name]
    path = directory / name
    if not path.is_file():
        with urllib.request.urlopen(url, timeout=60) as remote, path.open("wb") as local:
            shutil.copyfileobj(remote, local)
    if hashlib.sha256(path.read_bytes()).hexdigest() != checksum:
        raise ValueError(f"Checksum mismatch for {name}")
    return path


def signed_entries(directory):
    packed = (ROOT / "vendor/psiphon-servers.signed").read_bytes()
    package = json.loads(zlib.decompress(packed))
    data = package["data"].encode()
    key = ROOT / "vendor/psiphon-public.pem"
    public_text = "".join(key.read_text().splitlines()[1:-1])
    if base64.b64decode(package["signingPublicKeyDigest"]) != hashlib.sha256(public_text.encode()).digest():
        raise ValueError("Unexpected Psiphon signing key")
    signature = directory / "signature"
    signature.write_bytes(base64.b64decode(package["signature"], validate=True))
    subprocess.run(["openssl", "dgst", "-sha256", "-verify", str(key), "-signature", str(signature)],
                   input=data, check=True)
    if not data.strip():
        raise ValueError("Empty Psiphon server list")
    return data


def prepare():
    import sys
    cached = Path(sys.argv[1]).resolve() if len(sys.argv) > 1 else None
    with tempfile.TemporaryDirectory() as temporary:
        scratch = Path(temporary)
        sources = cached or scratch
        hev = fetch("hev-socks5-tunnel.aar", sources)
        data = signed_entries(scratch)
        assets = OUT / "assets"
        notices = assets / "licenses"
        notices.mkdir(parents=True, exist_ok=True)
        for abi, archive_arch in AETHER_ABIS.items():
            archive = fetch(f"aether-android-{archive_arch}.tar.gz", sources)
            libraries = OUT / "jni" / abi
            libraries.mkdir(parents=True, exist_ok=True)
            with tarfile.open(archive) as package:
                for member, library in (("aether", "libaether.so"), ("pt/psiphon-tunnel-core", "libpsiphon.so")):
                    with package.extractfile(member) as source, (libraries / library).open("wb") as destination:
                        shutil.copyfileobj(source, destination)
                if abi == "arm64-v8a":
                    for member in package.getmembers():
                        if member.isfile() and member.name.startswith("LICENSES/"):
                            (notices / Path(member.name).name).write_bytes(package.extractfile(member).read())
        shutil.copyfile(ROOT / "vendor/hev-LICENSE.txt", notices / "HEV-LICENSE.txt")
        shutil.copyfile(hev, OUT / hev.name)
        (assets / "psiphon-servers.txt").write_bytes(data)


if __name__ == "__main__":
    prepare()
