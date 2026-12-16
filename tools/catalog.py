import argparse
import hashlib
from pathlib import Path
import struct
import subprocess
import zlib


def generate(setup, folder):
    listing = subprocess.check_output(
        ["7z", "l", "-slt", "-sccUTF-8", str(setup)], text=True, encoding="utf-8"
    )
    header, entries = listing.split("----------\n", 1)
    if "Type = Nsis\n" not in header or "Solid = -\n" not in header:
        raise ValueError("expected a non-solid NSIS installer")
    stub = int(header.split("Embedded Stub Size = ")[1].splitlines()[0])
    archive = setup.read_bytes()
    start = stub + 32 + (struct.unpack_from("<I", archive, stub + 28)[0] & 0x7fffffff)
    lines = [hashlib.sha256(archive).hexdigest()]
    for block in entries.strip().split("\n\n"):
        info = dict(line.split(" = ", 1) for line in block.splitlines() if " = " in line)
        name = info["Path"].replace("\\", "/")
        if name == "Uninstall.exe":
            continue
        if any(part in {"", ".", ".."} for part in name.split("/")) or ":" in name or "\t" in name:
            raise ValueError(name)
        offset = start + int(info["Offset"])
        marker = struct.unpack_from("<i", archive, offset)[0]
        size = marker & 0x7fffffff
        if size != int(info["Packed Size"]):
            raise ValueError(name)
        content = archive[offset + 4:offset + 4 + size]
        if marker < 0:
            content = zlib.decompress(content, -15)
        if content != (folder / name).read_bytes():
            raise ValueError(f"installed file differs from setup at {name}")
        digest = hashlib.sha256(content).hexdigest()
        lines.append(f"{offset}\t{marker}\t{len(content)}\t{digest}\t{name}")
    if len(lines) == 1:
        raise ValueError("empty installer")
    dest = Path(__file__).resolve().parents[1] / "importer/assets/static/catalog.txt"
    dest.parent.mkdir(parents=True, exist_ok=True)
    dest.write_bytes(("\n".join(lines) + "\n").encode())
    print(f"verified {len(lines) - 1} files")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("setup", type=Path)
    parser.add_argument("folder", type=Path)
    args = parser.parse_args()
    generate(args.setup, args.folder)
