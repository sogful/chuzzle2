import hashlib
import io
import urllib.request
import shutil
from pathlib import Path
import subprocess
import tarfile
import xml.etree.ElementTree as xml
import zipfile
import zlib
import zstandard

apk = Path("build/runtime.apk")
digest = "5593adf02d807874fed7a734bdc90b9bbbdd85aae1f4403c38369f17799630dc"
folder = Path("build/pc-runtime")
tool = Path("build/apktool.jar")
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

def fetch(path, url, expected):
    source = path
    if not path.exists():
        source = path.with_suffix(".part")
        print("downloading", path.name, flush=True)
        with urllib.request.urlopen(url, timeout=90) as response, source.open("wb") as output:
            shutil.copyfileobj(response, output)
    if hashlib.sha256(source.read_bytes()).hexdigest() != expected:
        raise ValueError(f"checksum mismatch for {source}")
    if source != path:
        source.replace(path)

def prepare():
    fetch(apk, "https://github.com/brunodev85/winlator/releases/download/v11.3.0/Winlator_11.3.apk", digest)
    if not folder.exists():
        subprocess.run(["java", "-jar", tool, "d", "-s", apk, "-o", folder], check=True)
    for path in (folder / "assets").rglob("*.tzst"):
        archive(path)
    for path in (folder / "lib").rglob("*.so"):
        data = path.read_bytes()
        if b"/data/data/com.winlator" in data:
            path.write_bytes(relocate(data))


##########################################################################


def display():
    project = Path("build/display")
    if not project.exists():
        subprocess.run(["java", "-jar", tool, "d", "-r", "--no-assets", apk, "-o", project], check=True)
    source = project / "smali/com/winlator"

    def replace(path, signature, body):
        file = source / (path + ".smali")
        text = file.read_text(encoding="utf-8")
        start = text.index(signature) + len(signature)
        end = text.index(".end method", start)
        file.write_text(text[:start] + "\n" + body + "\n" + text[end:], encoding="utf-8")

    empty = "    .locals 0\n    return-void"
    replace("core/PreloaderDialog", ".method public declared-synchronized show(I)V", empty)
    replace("renderer/GLRenderer", ".method private renderCursor()V", empty)
    renderer = source / "renderer/GLRenderer.smali"
    text = renderer.read_text(encoding="utf-8")
    start = text.index(".method private renderWindowDrawable(")
    at = text.index("    iget-object v0, p1, Lcom/winlator/xserver/Drawable;->renderLock:", start)
    if ":gameframe" not in text[start:at]:
        guard = """    iget-object v0, p0, Lcom/winlator/renderer/GLRenderer;->xServer:Lcom/winlator/xserver/XServer;
    iget-object v0, v0, Lcom/winlator/xserver/XServer;->screenInfo:Lcom/winlator/xserver/ScreenInfo;
    iget-short v1, v0, Lcom/winlator/xserver/ScreenInfo;->width:S
    iget-short v2, p1, Lcom/winlator/xserver/Drawable;->width:S
    if-ne v1, v2, :skipwindow
    iget-short v1, v0, Lcom/winlator/xserver/ScreenInfo;->height:S
    iget-short v2, p1, Lcom/winlator/xserver/Drawable;->height:S
    if-eq v1, v2, :gameframe
    :skipwindow
    return-void
    :gameframe
"""
        renderer.write_text(text[:at] + guard + text[at:], encoding="utf-8")
    material = source / "renderer/material/WindowMaterial.smali"
    text = material.read_text(encoding="utf-8")
    sample = "vec4 texelColor = texture(windowTexture, vUV);"
    if sample in text:
        text = text.replace("precision mediump float;", "precision highp float;")
        text = text.replace("vec2 vUV;", "highp vec2 vUV;")
        text = text.replace(sample, "vec2 sz = vec2(textureSize(windowTexture, 0)); "
                            "vec2 p = vUV * sz - 0.5; "
                            "vec2 f = smoothstep(vec2(0.1), vec2(0.9), fract(p)); "
                            "vec4 texelColor = texture(windowTexture, (floor(p) + 0.5 + f) / sz);")
        material.write_text(text, encoding="utf-8")
    output = Path("build/display.apk")
    subprocess.run(["java", "-jar", tool, "b", project, "-o", output], check=True)
    dex = folder / "classes.dex"
    with zipfile.ZipFile(output) as package:
        data = bytearray(relocate(package.read("classes.dex")))
    data[12:32] = hashlib.sha1(data[32:]).digest()
    data[8:12] = zlib.adler32(data[12:]).to_bytes(4, "little")
    dex.write_bytes(data)

##########################################################################

def package(out):
    fetch(tool, "https://github.com/iBotPeaches/Apktool/releases/download/v2.11.1/apktool_2.11.1.jar",
          "56d59c524fc764263ba8d345754d8daf55b1887818b15cd3b594f555d249e2db")
    if not (folder / ".ready").exists():
        prepare()
        (folder / ".ready").touch()
    display()
    (folder / "res/values/launch.xml").write_text("""<resources>
    <style name="Launch" parent="@android:style/Theme.Material.NoActionBar">
        <item name="android:windowFullscreen">true</item>
        <item name="android:windowBackground">@android:color/black</item>
        <item name="android:windowDisablePreview">true</item>
        <item name="android:windowSplashScreenAnimatedIcon">@android:color/transparent</item>
        <item name="android:windowSplashScreenBackground">@android:color/black</item>
    </style>
</resources>""", encoding="utf-8")
    manifest = folder / "AndroidManifest.xml"
    original = Path("build/runtime.xml")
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
    shutil.copyfile("importer/assets/images/icon.png", folder / "res/drawable/chuzzle.png")
    app.set(android + "icon", "@drawable/chuzzle")
    app.set(android + "label", "PChuzzle 2!")
    app.set(android + "allowBackup", "false")
    first = app.find("activity")
    first.remove(first.find("intent-filter"))
    first.set(android + "exported", "false")
    app.append(entry.find("application/activity"))
    tree.write(manifest, encoding="utf-8", xml_declaration=True)
    subprocess.run(["java", "-jar", tool, "b", folder, "-o", out], check=True)
