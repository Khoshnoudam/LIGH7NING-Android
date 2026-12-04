"""Report ELF loading compatibility and check the artifacts needed for the VPN."""

import argparse
import struct
from pathlib import PurePosixPath
from zipfile import ZIP_DEFLATED, ZipFile


ABIS = {"arm64-v8a": (2, 183), "armeabi-v7a": (1, 40), "x86_64": (2, 62), "x86": (1, 3)}
BASE_LIBRARIES = {"libaether.so", "libgojni.so", "libhev-socks5-tunnel.so", "libhevsockstun.so", "libmmkv.so"}


def load_alignments(elf, abi):
    header = elf.read(64)
    word_size, machine = ABIS[abi]
    if header[:6] != b"\x7fELF" + bytes((word_size, 1)) or struct.unpack_from("<H", header, 18)[0] != machine:
        raise ValueError(f"Incorrect ELF header for {abi}")
    is_64 = word_size == 2
    table = struct.unpack_from("<Q" if is_64 else "<I", header, 32 if is_64 else 28)[0]
    entry_size, count = struct.unpack_from("<HH", header, 54 if is_64 else 42)
    elf.seek(table)
    for _ in range(count):
        entry = elf.read(entry_size)
        if struct.unpack_from("<I", entry)[0] == 1:  # PT_LOAD
            offset, address = struct.unpack_from("<QQ" if is_64 else "<II", entry, 8 if is_64 else 4)
            align = struct.unpack_from("<Q" if is_64 else "<I", entry, 48 if is_64 else 28)[0]
            yield align, offset, address


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk")
    parser.add_argument("abis", nargs="+", choices=sorted(ABIS))
    args = parser.parse_args()
    libraries = {abi: set() for abi in args.abis}
    with ZipFile(args.apk) as apk:
        if len(apk.namelist()) != len(set(apk.namelist())) or apk.testzip() is not None:
            raise SystemExit("APK ZIP has duplicate or corrupt entries")
        for item in apk.infolist():
            path = PurePosixPath(item.filename)
            if len(path.parts) != 3 or path.parts[0] != "lib" or path.suffix != ".so":
                continue
            _, abi, name = path.parts
            if abi not in libraries:
                raise SystemExit(f"Unexpected ABI {abi}")
            if item.compress_type != ZIP_DEFLATED:
                raise SystemExit(f"Unexpected packaging for {item.filename}")
            libraries[abi].add(name)
            with apk.open(item) as elf:
                alignments = list(load_alignments(elf, abi))
            if not alignments or any(align < 4096 or (offset - address) % 4096 for align, offset, address in alignments):
                raise SystemExit(f"Incompatible load segments in {item.filename}")
            supports_16k = all(align >= 16384 and (offset - address) % 16384 == 0 for align, offset, address in alignments)
            print(f"{abi}/{name}: {'4/16 KiB' if supports_16k else '4 KiB only'}")
            if abi == "arm64-v8a" and not supports_16k:
                raise SystemExit(f"{item.filename} cannot run natively on 16 KiB ARM64")
    for abi, found in libraries.items():
        required = BASE_LIBRARIES - {"libaether.so"} if abi == "x86" else BASE_LIBRARIES
        if abi != "x86":
            required = required | {"libpsiphon-tunnel-core.so", "liblyrebird.so"}
        if missing := required - found:
            raise SystemExit(f"Missing {abi} libraries: {sorted(missing)}")


if __name__ == "__main__":
    main()
