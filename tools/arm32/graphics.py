import hashlib
import io
import json
import os
import subprocess
import urllib.request
import zipfile
from pathlib import Path

import vklibs

root = vklibs.root
folder = root / "wrapper"
include = folder / "usr/include"
src = Path(__file__).resolve().parent
url = "https://storage.googleapis.com/chrome-for-testing-public/159.0.8154.112/linux64/chrome-headless-shell-linux64.zip"
digest = "698e182d4e1144476a76e1453057a7cd8b4a5532270ff8813942df620b02a802"
headers = (
    ("pool/main/v/vulkan-loader/libvulkan-dev_1.4.309.0-1_amd64.deb",
     "8d329d465e16168afff58b1bd0dd6db46aac2cc3f56054a481b25a04e90b345a"),
    ("pool/main/libx/libx11/libx11-dev_1.8.12-1_amd64.deb",
     "530de60c9c6dadd997ae7d74eca2a41b25e849373a5ad5dcdb619aa05713d6e0"),
    ("pool/main/x/xorgproto/x11proto-dev_2024.1-1_all.deb",
     "6a6764500eb8171d3cd6d793c09902974f8ea87bd20c68d9eac5f1eeaf3fc407"),
    ("pool/main/g/glibc/libc6-dev_2.41-12+deb13u5_amd64.deb",
     "858f4d477cc39324f3c6582cdebcf38928fb385bb17b40518c77a7dccd296428"),
)
members = {
    "libvk_swiftshader.so": "06a23d4e3abf6cc5c56f9508dfdd4fadb2ea678a03939ae04659ef01548e9c1d",
    "LICENSE.headless_shell": "d0bfa47bb631dadcf3b3003aefdc173685636f23899c369c918ee39d9821b53d",
}

##########################################################################

def driver():
    swift = root / "swift"
    swift.mkdir(exist_ok=True)
    if any(not (swift / name).exists() for name in members):
        with urllib.request.urlopen(url, timeout=150) as response:
            data = response.read()
        if hashlib.sha256(data).hexdigest() != digest:
            raise ValueError("Unexpected browser archive")
        with zipfile.ZipFile(io.BytesIO(data)) as archive:
            for name in members:
                (swift / name).write_bytes(archive.read("chrome-headless-shell-linux64/" + name))
    for name, checksum in members.items():
        if hashlib.sha256((swift / name).read_bytes()).hexdigest() != checksum:
            raise ValueError("Unexpected file " + name)
    return swift

def compile_guest(libs, libc, mesa):
    import tarfile
    for path, checksum in headers:
        with tarfile.open(fileobj=vklibs.payload(vklibs.download(path, checksum))) as archive:
            for item in archive:
                if item.isfile() and item.name.startswith("./usr/include/") and item.name.endswith(".h"):
                    dest = folder / item.name
                    if dest.resolve().is_relative_to(include.resolve()):
                        dest.parent.mkdir(exist_ok=True, parents=True)
                        dest.write_bytes(archive.extractfile(item).read())
    runtime = folder / "libc.so.6"
    runtime.write_bytes(libc)
    real = folder / "librealvk.so.1"
    loader = (libs / "libvulkan.so.1").read_bytes()
    if loader.count(b"libvulkan.so.1\0") != 1:
        raise ValueError("Unexpected Vulkan loader name")
    real.write_bytes(loader.replace(b"libvulkan.so.1\0", b"librealvk.so.1\0"))
    flags = ["-DLAVAPIPE"] if mesa else []
    for name in ("vkx", "frame"):
        subprocess.run(["clang", *flags, "--target=x86_64-linux-gnu", "-O2", "-fPIC", "-Wall", "-Werror",
                        "-isystem", include, "-isystem", include / "x86_64-linux-gnu",
                        "-c", src / (name + ".c"), "-o", folder / (name + ".o")], check=True)
    subprocess.run(["ld.lld.exe", "-shared", "-z", "defs", "-Bsymbolic-functions", "-soname", "libvulkan.so.1",
                    "-o", folder / "libvulkan.so.1", folder / "vkx.o", "--no-as-needed", real,
                    libs / "libX11-xcb.so.1", runtime], check=True)
    subprocess.run(["ld.lld.exe", "-pie", "--dynamic-linker", "/lib64/ld-linux-x86-64.so.2",
                    "-o", folder / "frame", folder / "frame.o", libs / "libvulkan.so.1",
                    root / "xlibs/libX11.so.6", runtime], check=True)

##########################################################################

def package(apk, libc):
    libs = vklibs.stage()
    mesa = os.environ.get("ARM32_LAVAPIPE") == "1"
    compile_guest(libs, libc, mesa)
    for _, _, _, name in vklibs.packages:
        if not name or name == "libvulkan.so.1":
            continue
        data = (libs / name).read_bytes()
        if name == "libxcb-shm.so.0":
            if b"MIT-SHM" not in data:
                raise ValueError("Missing shared memory extension name")
            data = data.replace(b"MIT-SHM", b"NO-SHMX")
        apk.writestr("assets/vulkan/" + name, data)
    for name in ("libvulkan.so.1", "librealvk.so.1", "frame"):
        apk.write(folder / name, "assets/vulkan/" + name)
    if mesa:
        backend = "libvulkan_lvp.so"
        directory = vklibs.stage_lvp()
        for _, _, _, name in vklibs.lavapipe:
            apk.write(directory / name, "assets/vulkan/" + name)
        for notice in vklibs.lvp_licenses.iterdir():
            apk.write(notice, "assets/licenses/lavapipe/" + notice.name)
    else:
        backend = "libvk_swiftshader.so"
        swift = driver()
        apk.write(swift / backend, "assets/vulkan/" + backend)
        apk.write(swift / "LICENSE.headless_shell", "assets/licenses/swiftshader")
    for notice in vklibs.licenses.iterdir():
        apk.write(notice, "assets/licenses/vulkan/" + notice.name)
    icd = {"library_path": backend, "api_version": "1.3.0"}
    apk.writestr("assets/vulkan/icd.json", json.dumps({"file_format_version": "1.0.0", "ICD": icd}))
