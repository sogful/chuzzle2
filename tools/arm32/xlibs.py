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
licenses = cache / "licenses"
output = root / "xlibs"
packages = (
    (
        "pool/main/libx/libx11/libx11-6_1.8.12-1_amd64.deb",
        "b5a3fd3bf8c8fd0364bfb9bea00dcba7fc301229bd02dded084632d31f5b0fb3",
        {
            "libX11.so.6.4.0": "libX11.so.6",
        },
    ),
    (
        "pool/main/libx/libxext/libxext6_1.3.4-1+b3_amd64.deb",
        "fc618ec40465e5ce48622606299cb47833efc3fb235ba15543b81f850722f443",
        {
            "libXext.so.6.4.0": "libXext.so.6",
        },
    ),
    (
        "pool/main/libx/libxi/libxi6_1.8.2-1_amd64.deb",
        "093d0903f35bb7a9f6815180ee040e6951fecf9b66c128cd72f064710210606e",
        {
            "libXi.so.6.1.0": "libXi.so.6",
        },
    ),
    (
        "pool/main/libx/libxrender/libxrender1_0.9.12-1_amd64.deb",
        "9d042dfd5e613be1e02e6ddd0c5c4adef19c5eb08f6db838c2eba672c496dca4",
        {
            "libXrender.so.1.3.0": "libXrender.so.1",
        },
    ),
    (
        "pool/main/libx/libxrandr/libxrandr2_1.5.4-1+b3_amd64.deb",
        "11e3490de93a8bbee3daba719cb8e1325a26fb3c125525c34bdcb7deb05eb9b2",
        {
            "libXrandr.so.2.2.0": "libXrandr.so.2",
        },
    ),
    (
        "pool/main/libx/libxcursor/libxcursor1_1.2.3-1_amd64.deb",
        "bb0dbf58b804faaa74ed9efdae61c4b14bb0b4855680798f63e5ca6a4954976b",
        {
            "libXcursor.so.1.0.2": "libXcursor.so.1",
        },
    ),
    (
        "pool/main/libx/libxfixes/libxfixes3_6.0.0-2+b4_amd64.deb",
        "3fdd95d86d8e9d63e11f52070935c8f9f912c36aa3b17338d969f7685f3ed4fb",
        {
            "libXfixes.so.3.1.0": "libXfixes.so.3",
        },
    ),
    (
        "pool/main/libx/libxxf86vm/libxxf86vm1_1.1.4-1+b4_amd64.deb",
        "f9f8487e536293e7ecf91fe7feb14e97e02a3aa652e207c661442dce775d3b14",
        {
            "libXxf86vm.so.1.0.0": "libXxf86vm.so.1",
        },
    ),
    (
        "pool/main/libx/libxcomposite/libxcomposite1_0.4.6-1_amd64.deb",
        "20e3c1d9b2135f0c8c4246a9fd26a51a57d5850c3b36ecc173c45d6be7328af3",
        {
            "libXcomposite.so.1.0.0": "libXcomposite.so.1",
        },
    ),
    (
        "pool/main/libx/libxcb/libxcb1_1.17.0-2+b1_amd64.deb",
        "5c222a72d11b866447da31693254f738430726e3e065a384e82687b2fd2f978b",
        {
            "libxcb.so.1.1.0": "libxcb.so.1",
        },
    ),
    (
        "pool/main/libx/libxau/libxau6_1.0.11-1_amd64.deb",
        "689a9f0e0ba3e2c65431f864871e303ee904de69dd28abfc462663fae030227f",
        {
            "libXau.so.6.0.0": "libXau.so.6",
        },
    ),
    (
        "pool/main/libx/libxdmcp/libxdmcp6_1.1.5-1_amd64.deb",
        "0740dc760916b2008b45417a42a8fd7dd5de370fb57d31373f15034cda8acf0b",
        {
            "libXdmcp.so.6.0.0": "libXdmcp.so.6",
        },
    ),
    (
        "pool/main/f/freetype/libfreetype6_2.13.3+dfsg-1+deb13u2_amd64.deb",
        "b57a449c874f2cc126a48149daa27b8d1a8935fbf1609ccfe28ca1610d00ee29",
        {
            "libfreetype.so.6.20.2": "libfreetype.so.6",
        },
    ),
    (
        "pool/main/f/fontconfig/libfontconfig1_2.15.0-2.3_amd64.deb",
        "7ae91ec59857cc8e375eb2bdd371a4a69daea38f7787d06d474a847867d852b1",
        {
            "libfontconfig.so.1.12.1": "libfontconfig.so.1",
        },
    ),
    (
        "pool/main/e/expat/libexpat1_2.9.0-1~deb13u1_amd64.deb",
        "feff874772cae904ae4d24e917b35664952bec4b4ae9100a4edda5a7fa746832",
        {
            "libexpat.so.1.13.0": "libexpat.so.1",
        },
    ),
    (
        "pool/main/libp/libpng1.6/libpng16-16t64_1.6.48-1+deb13u6_amd64.deb",
        "0f8034d1c2547760430c81e8d87e5d6acd533a3493c80cf76dbecd0343b6773c",
        {
            "libpng16.so.16.48.0": "libpng16.so.16",
        },
    ),
    (
        "pool/main/z/zlib/zlib1g_1.3.dfsg+really1.3.1-1+deb13u1_amd64.deb",
        "8c27c342230503b73dfde629642c3b352e87b554e06d60cf58772f236a305ceb",
        {
            "libz.so.1.3.1": "libz.so.1",
        },
    ),
    (
        "pool/main/b/brotli/libbrotli1_1.1.0-2+deb13u1_amd64.deb",
        "db46824c60fee46aff3cc0be3e5f736bc606cae669b1fb17516a41e8073251a9",
        {
            "libbrotlicommon.so.1.1.0": "libbrotlicommon.so.1",
            "libbrotlidec.so.1.1.0": "libbrotlidec.so.1",
        },
    ),
    (
        "pool/main/b/bzip2/libbz2-1.0_1.0.8-6_amd64.deb",
        "cba4cda04244b5e481bb15524bc3c983a7d1b6f330013b9b381706a2fcb65310",
        {
            "libbz2.so.1.0.4": "libbz2.so.1.0",
        },
    ),
)

##########################################################################

def extract(package):
    path, digest, files = package
    archive = cache / Path(path).name
    if archive.is_file():
        data = archive.read_bytes()
    else:
        with urllib.request.urlopen("https://deb.debian.org/debian/" + path, timeout=60) as response:
            data = response.read()
    if hashlib.sha256(data).hexdigest() != digest:
        raise ValueError("Unexpected package hash for " + archive.name)
    if not archive.exists():
        archive.write_bytes(data)

    found = set()
    with tarfile.open(fileobj=payload(data)) as deb:
        for member in deb:
            if not member.isfile():
                continue
            name = member.name.removeprefix("./")
            if name.endswith("/copyright") and name.startswith("usr/share/doc/"):
                (licenses / archive.name.split("_")[0]).write_bytes(deb.extractfile(member).read())
                continue
            directory, _, leaf = name.rpartition("/")
            if directory != "usr/lib/x86_64-linux-gnu" or leaf not in files:
                continue
            raw = deb.extractfile(member).read()
            if raw[:6] != b"\x7fELF\x02\x01" or raw[18:20] != b"\x3e\x00":
                raise ValueError("Expected an x86-64 library in " + archive.name)
            (output / files[leaf]).write_bytes(raw)
            found.add(leaf)
    if found != set(files):
        raise ValueError("Incomplete library set in " + archive.name)

def stage():
    output.mkdir(parents=True, exist_ok=True)
    licenses.mkdir(parents=True, exist_ok=True)
    with ThreadPoolExecutor(max_workers=4) as pool:
        list(pool.map(extract, packages))
    return output

if __name__ == "__main__":
    print(stage())
