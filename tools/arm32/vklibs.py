from concurrent.futures import ThreadPoolExecutor
import hashlib
from pathlib import Path
import sys
import tarfile
import urllib.request

repo = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(repo))
sys.path.insert(0, str(repo / "build/python"))
from tools.renderer import payload

root = repo / "build/arm32"
cache = root / "xcache"
output = root / "vklibs"
lvp = root / "lvp"
licenses = cache / "vk-licenses"
lvp_licenses = cache / "lvp-licenses"

packages = (
    (
        "pool/main/v/vulkan-loader/libvulkan1_1.4.309.0-1_amd64.deb",
        "f47da79cd140264fe21cceb08bc87a71bc7fec05819e4a421f3f518d21101a37",
        "libvulkan.so.1.4.309", "libvulkan.so.1",
    ),
    (
        "pool/main/g/gcc-14/libstdc++6_14.2.0-19_amd64.deb",
        "ab1fa05837aa7a92aae748fd07a18a35f7d18bb4a71c4724fe2bbf0e32089de0",
        "libstdc++.so.6.0.33", "libstdc++.so.6",
    ),
    (
        "pool/main/g/gcc-14/gcc-14-base_14.2.0-19_amd64.deb",
        "5b6825de4263824b78c4c51f6476414f3b4e89c2ab63e81dc8b9b5501e867cf6",
        "", "",
    ),
    (
        "pool/main/libx/libx11/libx11-xcb1_1.8.12-1_amd64.deb",
        "e05f94d21a932fba5b09b9b13d99df776b155d3bc792c0e294451df9ffe1ba25",
        "libX11-xcb.so.1.0.0", "libX11-xcb.so.1",
    ),
    (
        "pool/main/libx/libxcb/libxcb-dri3-0_1.17.0-2+b1_amd64.deb",
        "f446d42fb5fcebbb3e347368ba83616769fdb271d85b2f49048e337f3163d267",
        "libxcb-dri3.so.0.1.0", "libxcb-dri3.so.0",
    ),
    (
        "pool/main/libx/libxcb/libxcb-present0_1.17.0-2+b1_amd64.deb",
        "db95ea4630c55bd7f3281cb60ccf75b1627ef2f4399e1939f8f6161e584a92fb",
        "libxcb-present.so.0.0.0", "libxcb-present.so.0",
    ),
    (
        "pool/main/libx/libxcb/libxcb-randr0_1.17.0-2+b1_amd64.deb",
        "f5d9fe5fdf797918f81f0abf6cfd4270bd54659540cddb4da709ab7154523214",
        "libxcb-randr.so.0.1.0", "libxcb-randr.so.0",
    ),
    (
        "pool/main/libx/libxcb/libxcb-render0_1.17.0-2+b1_amd64.deb",
        "7f6e36978e0f70a590fbad4042a692c70b50ca7cbcdc53fa7e9d9ab87933acc6",
        "libxcb-render.so.0.0.0", "libxcb-render.so.0",
    ),
    (
        "pool/main/libx/libxcb/libxcb-shape0_1.17.0-2+b1_amd64.deb",
        "eb94a643d66714929053e78ff8f38a90ce8af4ed854e3cbca0b14f8bbccc7bfc",
        "libxcb-shape.so.0.0.0", "libxcb-shape.so.0",
    ),
    (
        "pool/main/libx/libxcb/libxcb-shm0_1.17.0-2+b1_amd64.deb",
        "d1777a813f484e89f3dcaadd1d5f2b1a13e9313b6bf70eded16d8ce743208fef",
        "libxcb-shm.so.0.0.0", "libxcb-shm.so.0",
    ),
    (
        "pool/main/libx/libxcb/libxcb-sync1_1.17.0-2+b1_amd64.deb",
        "0ce4770ed1505be9ddc6473045e4662d062aff2f3077ee684265f01cfb543559",
        "libxcb-sync.so.1.0.0", "libxcb-sync.so.1",
    ),
    (
        "pool/main/libx/libxcb/libxcb-xfixes0_1.17.0-2+b1_amd64.deb",
        "f9c1aafc18bf9e4662e34bbaf3bb00f1f4e8c2fc1dd786fdfb6cb9cb6c64fae7",
        "libxcb-xfixes.so.0.0.0", "libxcb-xfixes.so.0",
    ),
    (
        "pool/main/libx/libxshmfence/libxshmfence1_1.3.3-1_amd64.deb",
        "7b339e9e5b2349723d35af4df89bcc7aa456bbdf8ba1754358f9b44c3fe1f964",
        "libxshmfence.so.1.0.0", "libxshmfence.so.1",
    ),
)

lavapipe = (
    (
        "pool/main/m/mesa/mesa-vulkan-drivers_25.0.7-2+deb13u1_amd64.deb",
        "caf2f7d296b7522efe74e40a74bce762a3ce84c33b53b5e54e1248ac2e0a13a5",
        "libvulkan_lvp.so", "libvulkan_lvp.so",
    ),
    (
        "pool/main/l/llvm-toolchain-19/libllvm19_19.1.7-3+b1_amd64.deb",
        "db0d614d61345ca710fb73e75105f1ec6e38898fa7b3aa99fa7eb7d8b0a11d57",
        "libLLVM.so.19.1", "libLLVM.so.19.1",
    ),
    (
        "pool/main/z/z3/libz3-4_4.13.3-1_amd64.deb",
        "71383373523ef62d47eccf660cf6535c3febcbb3f88e54cb7a43124014b57359",
        "libz3.so.4", "libz3.so.4",
    ),
    (
        "pool/main/libd/libdrm/libdrm2_2.4.124-2_amd64.deb",
        "fe2276901c7cd7b8079de63072d37fe1cbeb4eb001a3bc1f1d662ad89aa0890e",
        "libdrm.so.2.124.0", "libdrm.so.2",
    ),
    (
        "pool/main/libe/libedit/libedit2_3.1-20250104-1_amd64.deb",
        "b002ea172b9c1e34a67bc497c523c67bb74c3f0a4e98113cb083990a1f1d3bfe",
        "libedit.so.2.0.75", "libedit.so.2",
    ),
    (
        "pool/main/n/ncurses/libtinfo6_6.5+20250216-2_amd64.deb",
        "8b9f6a7983e9418564e48a627518de4c03917b56efe68d7f3e93bd8fffa1cc10",
        "libtinfo.so.6.5", "libtinfo.so.6",
    ),
    (
        "pool/main/libb/libbsd/libbsd0_0.12.2-2_amd64.deb",
        "e5a85986fa6bec3307ab1bc860736b478b331882bc45e17675a7bdf88eecb43a",
        "libbsd.so.0.12.2", "libbsd.so.0",
    ),
    (
        "pool/main/libm/libmd/libmd0_1.1.0-2+b1_amd64.deb",
        "7244ec3839b61fac0c1884fe08aaa040f26e8f1f35f1f5d3482eacefd30d1b44",
        "libmd.so.0.1.0", "libmd.so.0",
    ),
    (
        "pool/main/libf/libffi/libffi8_3.4.8-2_amd64.deb",
        "0ebdc340de33333639c3c63874cd4b15ac2e83dfa1ef3053b7eefaf4919f4f68",
        "libffi.so.8.1.4", "libffi.so.8",
    ),
    (
        "pool/main/w/wayland/libwayland-client0_1.23.1-3_amd64.deb",
        "d1607e1db1a7c5378a2e5c6ae7b20f64dc6acf134f953d84a7f5204b74339f33",
        "libwayland-client.so.0.23.1", "libwayland-client.so.0",
    ),
    (
        "pool/main/libx/libxml2/libxml2_2.12.7+dfsg+really2.9.14-2.1+deb13u3_amd64.deb",
        "e0c6b63ce4602a036a526f60fe5e6c1586710688058d98fc1001b9b3147b7efd",
        "libxml2.so.2.9.14", "libxml2.so.2",
    ),
    (
        "pool/main/x/xz-utils/liblzma5_5.8.1-1+deb13u2_amd64.deb",
        "b38acab30f295bf1066a6632e31cbd0a1980f2924b38040cda131d5dea5384ec",
        "liblzma.so.5.8.1", "liblzma.so.5",
    ),
    (
        "pool/main/libz/libzstd/libzstd1_1.5.7+dfsg-1_amd64.deb",
        "2f6a2aeacfc925eba8b00ac9139bc4bfccf8cacb09eb93de067074b26948eef9",
        "libzstd.so.1.5.7", "libzstd.so.1",
    ),
)

##########################################################################

def download(path, digest):
    archive = cache / Path(path).name
    if archive.is_file():
        data = archive.read_bytes()
    else:
        with urllib.request.urlopen("https://deb.debian.org/debian/" + path, timeout=120) as response:
            data = response.read()
    if hashlib.sha256(data).hexdigest() != digest:
        raise ValueError("Unexpected package hash for " + archive.name)
    if not archive.exists():
        archive.write_bytes(data)

    return data

def extract(entry, destination, notices):
    path, digest, source, soname = entry
    data = download(path, digest)
    package = Path(path).name.split("_")[0]
    found = not source
    notice = package == "libstdc++6"
    with tarfile.open(fileobj=payload(data)) as deb:
        for member in deb:
            if not member.isfile():
                continue
            name = member.name.removeprefix("./")
            if name.startswith("usr/share/doc/") and name.endswith("/copyright"):
                (notices / package).write_bytes(deb.extractfile(member).read())
                notice = True
            elif source and name == "usr/lib/x86_64-linux-gnu/" + source:
                raw = deb.extractfile(member).read()
                if raw[:6] != b"\x7fELF\x02\x01" or raw[18:20] != b"\x3e\x00":
                    raise ValueError("Expected an x86-64 library in " + Path(path).name)
                (destination / soname).write_bytes(raw)
                found = True
    if not found or not notice:
        raise ValueError("Incomplete archive " + Path(path).name)

def collect(entries, destination, notices):
    destination.mkdir(parents=True, exist_ok=True)
    notices.mkdir(parents=True, exist_ok=True)
    with ThreadPoolExecutor(max_workers=3) as pool:
        tasks = [pool.submit(extract, entry, destination, notices) for entry in entries]
        for task in tasks:
            task.result()
    return destination

def stage():
    return collect(packages, output, licenses)

def stage_lvp():
    return collect(lavapipe, lvp, lvp_licenses)

if __name__ == "__main__":
    print(stage())
    if "--lavapipe" in sys.argv:
        print(stage_lvp())
