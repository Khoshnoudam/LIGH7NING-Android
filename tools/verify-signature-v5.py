"""Check V5 customer resource parity and verify the published APK contents."""
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile
from urllib.parse import urlsplit
from xml.etree import ElementTree as ET
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / "V2rayNG/app/src/main/res"
LANGUAGES = ("fa", "zh-rCN", "ru", "es")
PUBLIC_FILES = ("account.xml", "signature_v5.xml", "storm.xml", "locations.xml")
FORMATS = re.compile(r"%\d*\$?\d*[dsf]")
FORBIDDEN = re.compile(rb"DEMOPLAN0000|DEMOTRIA0000|DEMO(?:HOUR|DUAL|SOLO)0000|DemoAccountBackend|DemoLedger", re.I)


def resource_keys(path):
    return {item.attrib["name"]: item for item in ET.parse(path).getroot() if item.get("translatable") != "false"}


def parameters(item):
    return sorted(FORMATS.findall("".join(item.itertext())))


def verify_resources():
    for file in PUBLIC_FILES:
        original = resource_keys(RES / "values" / file)
        for language in LANGUAGES:
            translation = resource_keys(RES / f"values-{language}" / file)
            assert translation.keys() == original.keys(), (language, file, original.keys() ^ translation.keys())
            for key, item in original.items():
                local = translation[key]
                assert item.tag == local.tag, (language, key)
                if item.tag == "plurals":
                    assert local.find("item[@quantity='other']") is not None, (language, key)
                    default = parameters(item.find("item[@quantity='other']"))
                    assert all(parameters(child) == default for child in local), (language, key)
                else:
                    assert parameters(item) == parameters(local), (language, key)
    uri = os.environ.get("ORG_GRADLE_PROJECT_LIGH7NING_ACCOUNT_API", "").strip()
    if uri:
        endpoint = urlsplit(uri)
        assert endpoint.scheme == "https" and endpoint.hostname and endpoint.username is None
        assert endpoint.path in ("", "/") and not endpoint.query and not endpoint.fragment
    print("Five-locale resource parity and endpoint format verified.")


def verify_archive(path):
    print(f"{path.name}: {path.stat().st_size} bytes")
    with ZipFile(path) as bundle, tempfile.TemporaryDirectory() as directory:
        temporary = Path(directory) / "native.so"
        minimum_page = {}
        for entry in bundle.namelist():
            if entry.endswith(".dex") or "/assets/" in "/" + entry or entry.endswith(("resources.arsc", "resources.pb")):
                data = bundle.read(entry)
                assert not FORBIDDEN.search(data) and not FORBIDDEN.search(data.replace(b"\0", b"")), (
                    "An installable file contains retired entitlement fixtures", entry
                )
            if re.search(r"(?:^|/)lib/[^/]+/[^/]+\.so$", entry):
                abi, native_name = entry.split("/")[-2:]
                temporary.write_bytes(bundle.read(entry))
                program_headers = subprocess.check_output(["readelf", "-lW", temporary], text=True)
                alignments = [int(line.split()[-1], 0) for line in program_headers.splitlines()
                              if line.strip().startswith("LOAD ")]
                assert alignments, native_name
                minimum_page.setdefault(abi, []).append((native_name, min(alignments)))
        for abi, files in sorted(minimum_page.items()):
            lower = ", ".join(f"{name}={page}" for name, page in files if page < 16384)
            print(f"  {abi}: {len(files)} ELF binaries, 16 KiB LOAD alignment: {lower or 'all present'}")


if __name__ == "__main__":
    if len(sys.argv) == 1:
        verify_resources()
    for filename in sys.argv[1:]:
        verify_archive(Path(filename))
