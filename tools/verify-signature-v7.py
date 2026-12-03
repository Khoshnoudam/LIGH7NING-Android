"""Verify the six approved lossless artworks in the actual Android package."""
from hashlib import sha256
from pathlib import PurePosixPath
import sys
from zipfile import ZipFile

APPROVED = {
    'button_connected.webp': '568cc56906639522b3f5d9f9f8e282072e0531bf254925271ea9e9310e7489c9',
    'button_connecting.webp': 'ecdffe6c983d1cd042e7853a8e5babc3f09ecf38d0a62f05fc33776f87fb5b38',
    'button_disconnected.webp': '45535ed425c4c9e33390c7d8f7b697ff6790c9e76fa0688b1594fe89a191923f',
    'storm_connected.webp': '3316a78343ec0a34840d487bf826f267d470210010d48f28dab88ad58ec534c0',
    'storm_connecting.webp': '88fefb8fda91cc60467693e0a448b95fe11024571d1ae6460c64276c925992f5',
    'storm_disconnected.webp': '7c9241c944c823a4e52183a048e9923fa08114f740e2ebffe40a3800a68efd98',
}

FORBIDDEN = {
    "approved_v7_triptych.png", "asset_preview.png", "button_connecting_reference.png",
    "storm_connected_reference_composite.webp", "bolt_connected_3d.webp",
    "bolt_connecting_3d.webp", "bolt_disconnected_3d.webp",
}

for path in sys.argv[1:]:
    with ZipFile(path) as archive:
        actual = {}
        for location in archive.namelist():
            filename = PurePosixPath(location).name
            if filename in FORBIDDEN:
                raise SystemExit(f"Unexpected reference material in package: {filename}")
            if filename in APPROVED and location.startswith(("res/", "base/res/")):
                if filename in actual:
                    raise SystemExit(f"Duplicate drawable {filename}")
                actual[filename] = sha256(archive.read(location)).hexdigest()
        if actual != APPROVED:
            raise SystemExit(f"Approved artwork verification failed in {path}: {actual.keys()}")
        for name, digest in sorted(actual.items()):
            print(f"{digest}  {name}")
