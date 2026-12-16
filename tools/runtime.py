import hashlib
import io
import os
import shutil
from pathlib import Path
import subprocess
import tarfile
import xml.etree.ElementTree as xml
import zlib
import zstandard

apk = Path(".claude/runtime.apk")
digest = "5593adf02d807874fed7a734bdc90b9bbbdd85aae1f4403c38369f17799630dc"
folder = Path(".claude/pc-runtime")
tool = Path(os.environ.get("APKTOOL_JAR", r"H:\Users\Admin\Downloads\apktool.jar"))
android = "{http://schemas.android.com/apk/res/android}"
xml.register_namespace("android", android[1:-1])

##########################################################################

def relocate(data):
    old = b"/data/data/com.winlator/"
    new = b"/data/data/com.cv.Chuzzle2/"
    for source, target in ((b"files", b"fs"), (b"cache", b"ca"), (b"storage", b"stor")):
        data = data.replace(old + source, new + target)
    if old in data:
        raise ValueError("unrecognized runtime path")
    return data

def archive(path):
    with zstandard.ZstdDecompressor().stream_reader(path.open("rb")) as stream:
        data = stream.read()
    if b"/data/data/com.winlator" not in data:
        return
    updated = bytearray(relocate(data))
    with tarfile.open(fileobj=io.BytesIO(data), mode="r:") as tar:
        for item in tar:
            start = item.offset_data - 512
            header = updated[start:start + 512]
            if header != data[start:start + 512]:
                header[148:156] = b" " * 8
                updated[start + 148:start + 156] = b"%06o\0 " % sum(header)
    tmp = path.with_suffix(".new")
    tmp.write_bytes(zstandard.ZstdCompressor(level=3).compress(updated))
    tmp.replace(path)

def prepare():
    if hashlib.sha256(apk.read_bytes()).hexdigest() != digest:
        raise ValueError("expected Winlator 11.3")
    if not folder.exists():
        subprocess.run(["java", "-jar", tool, "d", "-s", apk, "-o", folder], check=True)
    for path in (folder / "assets").rglob("*.tzst"):
        archive(path)
    for path in (folder / "lib").rglob("*.so"):
        data = path.read_bytes()
        if b"/data/data/com.winlator" in data:
            path.write_bytes(relocate(data))
    dex = folder / "classes.dex"
    data = bytearray(relocate(dex.read_bytes()))
    data[12:32] = hashlib.sha1(data[32:]).digest()
    data[8:12] = zlib.adler32(data[12:]).to_bytes(4, "little")
    dex.write_bytes(data)

##########################################################################

def package(out):
    if not (folder / ".ready").exists():
        prepare()
        (folder / ".ready").touch()
    manifest = folder / "AndroidManifest.xml"
    original = Path(".claude/runtime.xml")
    if not original.exists():
        original.write_bytes(manifest.read_bytes())
    tree = xml.parse(original)
    root = tree.getroot()
    app = root.find("application")
    for node in root.findall("uses-permission"):
        if node.get(android + "name").endswith(("EXTERNAL_STORAGE", "POST_NOTIFICATIONS")):
            root.remove(node)
    for provider in app.findall("provider"):
        key = android + "authorities"
        provider.set(key, provider.get(key).replace("com.winlator", "com.cv.Chuzzle2"))
    entry = xml.parse("AndroidManifest.xml").getroot()
    root.set("package", entry.get("package"))
    shutil.copyfile("icon.png", folder / "res/drawable/chuzzle.png")
    app.set(android + "icon", "@drawable/chuzzle")
    app.set(android + "label", "PChuzzle 2!")
    app.set(android + "allowBackup", "false")
    first = app.find("activity")
    first.remove(first.find("intent-filter"))
    first.set(android + "exported", "false")
    app.append(entry.find("application/activity"))
    tree.write(manifest, encoding="utf-8", xml_declaration=True)
    subprocess.run(["java", "-jar", tool, "b", folder, "-o", out], check=True)
