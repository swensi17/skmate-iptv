#!/usr/bin/env python3
"""Packs the player engine the app downloads by itself, and checks the sums pinned in the app.

    pack.py out         writes <name>-<version>-<abi>.zip into out/ and prints the sums
    pack.py --check     fails unless EnginePacks.kt pins exactly the libraries in jniLibs

The app pins the SHA-256 of each library, the file it loads, and not of the archive: another zlib packs the same
library into other bytes.
"""
import hashlib
import re
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
LIBS = ROOT / "app/src/main/jniLibs"
PINS = ROOT / "engine/player-core/src/main/java/tv/own/owntv/player/engine/EnginePacks.kt"
FILES = ("libvlc.so", "libvlcjni.so")
ABIS = ("armeabi-v7a", "arm64-v8a", "x86_64")


def main() -> int:
    if len(sys.argv) != 2:
        print(__doc__)
        return 2
    check = sys.argv[1] == "--check"
    pins, bad = PINS.read_text("utf-8").replace("_", ""), 0
    version = re.search(r'VLC_?VERSION = "([^"]+)"', PINS.read_text("utf-8")).group(1)
    for abi in ABIS:
        libs = {name: (LIBS / abi / name).read_bytes() for name in FILES}
        for name, data in libs.items():
            sha = hashlib.sha256(data).hexdigest()
            pinned = sha in pins and str(len(data)) in pins
            bad += not pinned
            print(f"{abi} {name} {len(data)} {sha}{'' if pinned else '  NOT PINNED in ' + PINS.name}")
        if check:
            continue
        out = Path(sys.argv[1])
        out.mkdir(parents=True, exist_ok=True)
        path = out / f"vlc-{version}-{abi}.zip"
        with zipfile.ZipFile(path, "w", zipfile.ZIP_DEFLATED, compresslevel=9) as z:
            for name, data in libs.items():
                info = zipfile.ZipInfo(name, (2020, 1, 1, 0, 0, 0))
                info.compress_type = zipfile.ZIP_DEFLATED
                z.writestr(info, data, compresslevel=9)
        packed = path.read_bytes()
        print(f"{path.name} {len(packed)} {hashlib.sha256(packed).hexdigest()}")
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main())
