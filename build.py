import os
from pathlib import Path
import subprocess
import zipfile
import sys

root = Path(__file__).resolve().parent
os.chdir(root)
sdk = Path(os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT") or Path(os.environ["LOCALAPPDATA"]) / "Android/Sdk")
tools = sdk / "build-tools/36.1.0"
jar = sdk / "platforms/android-36/android.jar"
out = Path("build")
classes = out / "classes"
classes.mkdir(parents=True, exist_ok=True)
jdk = Path(subprocess.check_output(["where.exe", "javac"], text=True).splitlines()[0]).parent
os.environ["JAVA_HOME"] = str(jdk.parent)
os.environ["PATH"] = str(jdk) + os.pathsep + os.environ["PATH"]

##########################################################################

def run(*args):
    subprocess.run(list(map(str, args)), check=True)

if not jar.exists() or not (tools / "d8.bat").exists():
    sys.exit("install platforms;android-36 and build-tools;36.1.0 in the Android SDK or set ANDROID_HOME")
sys.path.insert(0, str(out / "python"))
try:
    import zstandard
except ImportError:
    run(sys.executable, "-m", "pip", "install", "--target", out / "python", "zstandard==0.23.0")
from tools import compact, runtime, renderer

software = renderer.build(out)

run("javac", "-source", "8", "-target", "8", "-classpath", jar, "-d", classes, *Path("src").rglob("*.java"))
run(tools / "d8.bat", "--lib", jar, "--min-api", 26, "--output", out, *classes.rglob("*.class"))
base = out / "base.apk"
if not base.exists() or any(p.stat().st_mtime > base.stat().st_mtime for p in
                            [Path("AndroidManifest.xml"), Path("tools/runtime.py"), Path("importer/assets/images/icon.png")]):
    runtime.package(base)
compact.package(base, out / "combined.apk", runtime.folder)
with zipfile.ZipFile(out / "combined.apk", "a", compression=zipfile.ZIP_DEFLATED) as package:
    package.writestr("assets/queue.so", renderer.compile_library(out, "queue"))
    for shader in Path("src").glob("*.shader"):
        package.write(shader, "assets/" + shader.name)
    package.write(software, "assets/renderer.tzst", compress_type=zipfile.ZIP_STORED)
    package.write(out / "classes.dex", "classes2.dex")
    for asset in Path("importer").rglob("*"):
        if asset.is_file():
            package.write(asset, "assets/" + asset.as_posix())
run(tools / "zipalign.exe", "-f", "4", out / "combined.apk", out / "aligned.apk")
key = out / "debug.jks"
if not key.exists():
    run("keytool", "-genkeypair", "-keystore", key, "-alias", "dev", "-keyalg", "RSA",
        "-storepass", "android", "-keypass", "android", "-dname", "CN=Debug", "-validity", 3650)
run(tools / "apksigner.bat", "sign", "--ks", key, "--ks-pass", "pass:android", "--out", out / "chuzzle2.apk", out / "aligned.apk")
run(tools / "apksigner.bat", "verify", out / "chuzzle2.apk")
