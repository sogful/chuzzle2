import shutil
import struct
import subprocess
import tarfile
import zipfile
from pathlib import Path

import zstandard

from tools import runtime

packages = (
    (
        "pool/main/l/llvm-toolchain-15/llvm-15-dev_15.0.6-4+b1_arm64.deb",
        "787fbf137aff14d522696c107c9fe2767c07bc7c8d1cc74ab27ea87ea8f52e48",
    ),
    (
        "pool/main/g/gcc-12/libgcc-12-dev_12.2.0-14+deb12u1_arm64.deb",
        "c83d28b7c3397c25f15ae17783fce78716a3d7cd415940940cc2af8dc4db8d6d",
    ),
    (
        "pool/main/g/gcc-12/gcc-12-base_12.2.0-14+deb12u1_arm64.deb",
        "674cf6cba6d432bd200c45fe866c1652c7a53523cc2e7a613e05bc4abf7b5440",
    ),
    (
        "pool/main/g/glibc/libc6-dev_2.36-9+deb12u14_arm64.deb",
        "8bc395bf2ee9939f1a6ae395f974cffdcf541d98f99adfe89ce7e4bef36d159e",
    ),
)

libraries = (
    "libz.so.1.3.1", "libstdc++.so.6.0.32", "libgcc_s.so.1",
    "libm.so.6", "libc.so.6", "ld-linux-aarch64.so.1",
)

##########################################################################


def symbols(data, imports):
    if data[:6] != b"\x7fELF\x02\x01" or data[18:20] != b"\xb7\x00":
        raise ValueError("expected an ARM64 library")
    offset, = struct.unpack_from("<Q", data, 40)
    stride, count = struct.unpack_from("<HH", data, 58)
    sections = [struct.unpack_from("<IIQQQQIIQQ", data, offset + i * stride) for i in range(count)]
    table = next(section for section in sections if section[1] == 11)
    strings = sections[table[6]][4]
    result = set()
    for pos in range(table[4], table[4] + table[5], table[9]):
        index, _, _, section = struct.unpack_from("<IBBH", data, pos)
        if (section == 0) != imports:
            continue
        start = strings + index
        name = data[start:data.index(b"\0", start)].decode("ascii")
        if "llvm" in name.lower():
            result.add(name)
    return sorted(result)


def extract_runtime(folder):
    runtime.fetch(runtime.apk, "https://github.com/brunodev85/winlator/releases/download/v11.3.0/Winlator_11.3.apk",
                  runtime.digest)
    pending = set(libraries)
    with zipfile.ZipFile(runtime.apk) as apk, apk.open("assets/rootfs.tzst") as asset:
        with zstandard.ZstdDecompressor().stream_reader(asset) as stream:
            with tarfile.open(fileobj=stream, mode="r|", bufsize=1048576) as files:
                for item in files:
                    path = Path(item.name)
                    if item.isfile() and path.parent == Path("usr/lib") and path.name in pending:
                        (folder / path.name).write_bytes(files.extractfile(item).read())
                        pending.remove(path.name)
                        if not pending:
                            return
    raise ValueError(f"missing runtime libraries {sorted(pending)}")


def extract_static(folder, archive, out):
    from tools import renderer

    inputs = []
    for path, digest in packages:
        package, data = renderer.fetch(path, digest, out / "debian")
        with tarfile.open(fileobj=renderer.payload(data), mode="r|*", bufsize=1048576) as files:
            for item in files:
                if not item.isfile():
                    continue
                name = Path(item.name).name
                if name == "copyright" and item.name.endswith(f"/doc/{package}/copyright"):
                    renderer.add(archive, f"license-{package}.txt", files.extractfile(item).read())
                elif name in ("libgcc.a", "libc_nonshared.a") or (name.startswith("libLLVM") and name.endswith(".a")):
                    (folder / name).write_bytes(files.extractfile(item).read())
                    inputs.append(name)
    return sorted(inputs)


##########################################################################


def build(out, archive, mesa, terminfo):
    folder = (out / "llvm").resolve()
    folder.mkdir(exist_ok=True)
    (folder / "libtinfo.so.6").write_bytes(terminfo)
    extract_runtime(folder)
    inputs = extract_static(folder, archive, out)
    exports = symbols(mesa, True)
    if not exports:
        raise ValueError("missing LLVM imports")
    script = "LLVM_15 { global:\n" + ";\n".join(exports) + ";\nlocal: *; };\n"
    (folder / "llvm.map").write_text(script, encoding="ascii")
    name = "libLLVM-15.so.1"
    linker = shutil.which("ld.lld")
    args = [linker] if linker else [(out / "python/ziglang/zig.exe").resolve(), "ld.lld"]
    args.extend(["-m", "aarch64elf", "-shared", "-s", "--gc-sections", "--version-script=llvm.map",
                 "-soname", name, "-o", name, "-z", "defs", "--as-needed"])
    args.extend("--undefined=" + symbol for symbol in exports)
    args.extend(inputs)
    args.extend(["libtinfo.so.6", *libraries])
    subprocess.run(args, cwd=folder, check=True)
    result = (folder / name).read_bytes()
    if symbols(result, False) != exports:
        raise ValueError("LLVM exports do not match the renderer")
    return result
