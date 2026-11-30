#!/usr/bin/env python3
"""Fetch pinned upstream engines and verify the bundled signed Psiphon entries."""
import base64
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import tarfile
import tempfile
import urllib.request
import zlib
import zipfile

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "app/vendor"
AETHER_ABIS = {
    "arm64-v8a": "arm64",
    "armeabi-v7a": "armv7",
    "x86_64": "x86_64",
}
AETHER_RELEASES = {
    "2.4.0": {
        "arm64": "02f1a1d673cf2f3e5592c90ce7ef4d6f03e218d41a333bdd175e0da92ce2073c",
        "armv7": "13a170d175eab5a64d69c6fa3c174430754f01171d616a00eba0b3598315da1d",
        "x86_64": "b8d18baf6b1efe120d04109f819d08ca822c1fafeb3d61297b0e035cf095ae07",
    },
    "2.3.0": {
        "arm64": "038748745244828ea41a808958f16a1c25053dc61db977c95ceb2d3a0b2f7970",
        "armv7": "9e9c59b188ff235053ae22b9f007f31de3e9bc71c8252ef73b0d626b85b64dae",
        "x86_64": "9acd35dc7bafd4bbf0f4bd8337cb26c4efe6ab0d84ec01d1a0a9fa68168b09c1",
    },
}
HEV_COMMIT = "75dbc1e9ace6c70d3d1b94df7c283efe1de7effc"
SOURCES = {
    "hev-socks5-tunnel.aar": (
        "https://github.com/heiher/hev-socks5-tunnel/releases/download/2.20.0/hev-socks5-tunnel.aar",
        "ae8a2e96b80b4eccccd037805a4bb4a278090c89dbcae8bc6fcb7634e9a255b9",
    ),
}


def fetch(name, directory, url, checksum):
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


def build_hev(scratch, aar):
    source = scratch / "jni"
    subprocess.run(["git", "init", str(source)], check=True)
    subprocess.run(["git", "fetch", "--depth=1", "https://github.com/heiher/hev-socks5-tunnel.git",
                    HEV_COMMIT], cwd=source, check=True)
    subprocess.run(["git", "checkout", "--detach", "FETCH_HEAD"], cwd=source, check=True)
    subprocess.run(["git", "submodule", "update", "--init", "--recursive", "--depth=1"],
                   cwd=source, check=True)
    ndk = Path(os.environ["ANDROID_NDK_HOME"])
    builder = ndk / ("ndk-build.cmd" if os.name == "nt" else "ndk-build")
    subprocess.run([str(builder), "-j2", "APP_PLATFORM=android-24",
                    "APP_ABI=" + " ".join(AETHER_ABIS)], cwd=scratch, check=True)
    with zipfile.ZipFile(aar) as java_api:
        (OUT / "hev-socks5-tunnel.jar").write_bytes(java_api.read("classes.jar"))
    for abi in AETHER_ABIS:
        library = "libhev-socks5-tunnel.so"
        shutil.copyfile(scratch / "libs" / abi / library, OUT / "jni" / abi / library)


def prepare():
    import sys
    cached = Path(sys.argv[1]).resolve() if len(sys.argv) > 1 else None
    with tempfile.TemporaryDirectory() as temporary:
        scratch = Path(temporary)
        sources = cached or scratch
        data = signed_entries(scratch)
        assets = OUT / "assets"
        notices = assets / "licenses"
        notices.mkdir(parents=True, exist_ok=True)
        for version, checksums in AETHER_RELEASES.items():
            suffix = "_legacy" if version == "2.3.0" else ""
            for abi, archive_arch in AETHER_ABIS.items():
                name = f"aether-android-{archive_arch}.tar.gz"
                url = f"https://github.com/CluvexStudio/Aether/releases/download/v{version}/{name}"
                archive = fetch(f"{version}-{name}", sources, url, checksums[archive_arch])
                libraries = OUT / "jni" / abi
                libraries.mkdir(parents=True, exist_ok=True)
                with tarfile.open(archive) as package:
                    for member, library in (("aether", "libaether"), ("pt/psiphon-tunnel-core", "libpsiphon"),
                                            ("pt/lyrebird", "liblyrebird")):
                        with package.extractfile(member) as source, (libraries / f"{library}{suffix}.so").open("wb") as destination:
                            shutil.copyfileobj(source, destination)
                    if abi == "arm64-v8a":
                        for member in package.getmembers():
                            if member.isfile() and member.name.startswith("LICENSES/"):
                                (notices / Path(member.name).name).write_bytes(package.extractfile(member).read())
        shutil.copyfile(ROOT / "vendor/hev-LICENSE.txt", notices / "HEV-LICENSE.txt")
        (assets / "psiphon-servers.txt").write_bytes(data)
        name = "hev-socks5-tunnel.aar"
        build_hev(scratch, fetch(name, sources, *SOURCES[name]))


if __name__ == "__main__":
    prepare()
