import shutil
import subprocess
import sys
import zstandard
import hashlib
import io
import json
from pathlib import Path
import tarfile
import urllib.request

packages = (
    (
        "pool/main/libb/libbsd/libbsd0_0.11.7-2_arm64.deb",
        "ef00f132ddd268ee67d756998723ee18543db27ab34930c0a9f1cff75cf55382",
        "libbsd.so.0",
    ),
    (
        "pool/main/libe/libedit/libedit2_3.1-20221030-2_arm64.deb",
        "6ca1e355586ebfcfe8122b4d317fcaad4a9a10ca455c6a9bbd36f55bf4be85d3",
        "libedit.so.2",
    ),
    (
        "pool/main/libf/libffi/libffi8_3.4.4-1_arm64.deb",
        "80b5c36177dc0e29d531c7eddbed3cc7355cb490e49f8cfa5959572d161f27b3",
        "libffi.so.8",
    ),
    (
        "pool/main/i/icu/libicu72_72.1-3+deb12u1_arm64.deb",
        "4f5d892fd81110435e45ed0a5f1b12899d7ff989d51db283cbc043f5631646d8",
        "libicudata.so.72 libicuuc.so.72",
    ),
    (
        "pool/main/l/llvm-toolchain-15/libllvm15_15.0.6-4+b1_arm64.deb",
        "9eecca617a53fb80ce0de5c6f475817528b3284cd43eec3863126715dc850dd2",
        "libLLVM-15.so.1",
    ),
    (
        "pool/main/x/xz-utils/liblzma5_5.4.1-1+deb12u1_arm64.deb",
        "647ce9d81e41c30071ce6ac0d3324579216a33aaa1d28971d6952315f6a95a75",
        "liblzma.so.5",
    ),
    (
        "pool/main/libm/libmd/libmd0_1.0.4-2_arm64.deb",
        "99a8c7dd591fae9fb37d8bf8dfdffa850e207fa405b3198c5b24711a5f972381",
        "libmd.so.0",
    ),
    (
        "pool/main/n/ncurses/libtinfo6_6.4-4_arm64.deb",
        "baef0f6776f84c7eed4f1146d6e5774689567dad43216894d41da02e6608e4b3",
        "libtinfo.so.6",
    ),
    (
        "pool/main/w/wayland/libwayland-client0_1.21.0-1_arm64.deb",
        "ae390cc04c2eb1de90b9a6373505b22c730ada5e72daa50c507b7f99c12faf06",
        "libwayland-client.so.0",
    ),
    (
        "pool/main/libx/libxcb/libxcb-xfixes0_1.15-1_arm64.deb",
        "e6cfc1f2a68d4c7f0c10e8bf24ebab20d791ba96ec1ca70824ccd927f0fa9e21",
        "libxcb-xfixes.so.0",
    ),
    (
        "pool/main/libx/libxml2/libxml2_2.9.14+dfsg-1.3~deb12u6_arm64.deb",
        "0bc00975e459387535a4bbabe98a398f0e77c9ab82474face18d01ae8ed0dae4",
        "libxml2.so.2",
    ),
    (
        "pool/main/libx/libxshmfence/libxshmfence1_1.3-1_arm64.deb",
        "fa2edaae6902681ecd02534dcdf8389ac48714d3385d572cc17747160957acc8",
        "libxshmfence.so.1",
    ),
    (
        "pool/main/z/z3/libz3-4_4.8.12-3.1_arm64.deb",
        "115080b0aee2d75f316da4be24c8a5e88ed7c362c7b4a4cd13f3af9b9da130f2",
        "libz3.so.4",
    ),
    (
        "pool/main/m/mesa/mesa-vulkan-drivers_22.3.6-1+deb12u2_arm64.deb",
        "87e4b4314ff48a4135cec1029e332223ec432cf8d68ac94f2ba5895bbe3facb4",
        "libvulkan_lvp.so",
    ),
)

##########################################################################


def fetch(path, digest, cache):
    package = path.split("/")[-1].split("_")[0]
    file = cache / (package + ".deb") if cache else None
    if file and file.exists():
        data = file.read_bytes()
    else:
        with urllib.request.urlopen("https://deb.debian.org/debian/" + path, timeout=60) as response:
            data = response.read()
    if hashlib.sha256(data).hexdigest() != digest:
        raise ValueError(f"invalid checksum for {package}")
    if file and not file.exists():
        file.parent.mkdir(parents=True, exist_ok=True)
        file.write_bytes(data)
    return package, data


def payload(data):
    if not data.startswith(b"!<arch>\n"):
        raise ValueError("invalid Debian archive")
    pos = 8
    while pos < len(data):
        header = data[pos:pos + 60]
        size = int(header[48:58])
        pos += 60
        if header.startswith(b"data.tar."):
            return io.BytesIO(data[pos:pos + size])
        pos += size + size % 2
    raise ValueError("package has no data tarball")


def add(archive, name, data, mode=0o644):
    entry = tarfile.TarInfo(name)
    entry.mode = mode
    entry.size = len(data)
    archive.addfile(entry, io.BytesIO(data))


def unpack(archive, package, data, names):
    missing = set(names.split()) | {"copyright"}
    if package == "mesa-vulkan-drivers":
        missing.add("lvp.json")
    with tarfile.open(fileobj=payload(data), mode="r|*", bufsize=1048576) as files:
        for entry in files:
            if not entry.isfile():
                continue
            path = entry.name.removeprefix("./")
            if path == f"usr/share/doc/{package}/copyright":
                add(archive, f"license-{package}.txt", files.extractfile(entry).read())
                missing.remove("copyright")
            elif path == "usr/share/vulkan/icd.d/lvp_icd.aarch64.json":
                manifest = json.load(files.extractfile(entry))
                manifest["ICD"]["library_path"] = "libvulkan_lvp.so"
                add(archive, "lvp.json", json.dumps(manifest).encode())
                missing.remove("lvp.json")
            elif path.startswith(("lib/aarch64-linux-gnu/", "usr/lib/aarch64-linux-gnu/")):
                filename = path.split("/")[-1]
                for soname in names.split():
                    if filename == soname or filename.startswith(soname + "."):
                        content = files.extractfile(entry).read()
                        if content[:6] != b"\x7fELF\x02\x01" or content[18:20] != b"\xb7\x00":
                            raise ValueError(f"expected ARM64 library {filename}")
                        add(archive, soname, content, 0o755)
                        missing.remove(soname)
                        break
    if missing:
        raise ValueError(f"missing files in {package} {sorted(missing)}")


##########################################################################


def compile_regions(out):
    if shutil.which("clang") and shutil.which("ld.lld"):
        compiler = ["clang", "--target=aarch64-linux-gnu", "-fuse-ld=lld"]
    else:
        zig = out / "python/ziglang/zig.exe"
        if not zig.is_file():
            subprocess.run([sys.executable, "-m", "pip", "install", "--target", out / "python",
                            "ziglang==0.13.0"], check=True)
        compiler = [zig, "cc", "-target", "aarch64-linux-gnu"]
    library = out / "regions.so"
    subprocess.run([*compiler, "-nostdlib", "-shared", "-fPIC", "-O2", "src/regions.c",
                    "-o", library], check=True)
    return library.read_bytes()


def build(out):
    output = out / "renderer.tzst"
    if output.exists() and all(p.stat().st_mtime < output.stat().st_mtime
                               for p in (Path(__file__), Path("src/regions.c"))):
        return output
    stage = output.with_suffix(".partial")
    regions = compile_regions(out)
    with stage.open("wb") as stream:
        with zstandard.ZstdCompressor(level=5).stream_writer(stream) as compressed:
            with tarfile.open(fileobj=compressed, mode="w|", format=tarfile.USTAR_FORMAT) as archive:
                add(archive, "regions.so", regions, 0o755)
                for path, digest, names in packages:
                    package, data = fetch(path, digest, out / "debian")
                    unpack(archive, package, data, names)
    stage.replace(output)
    return output
