import os
from pathlib import Path
import subprocess
import zipfile
from tempfile import TemporaryDirectory

src = Path(__file__).resolve().parent
out = src.parents[1] / "build/native"
out.mkdir(parents=True, exist_ok=True)
sdk = Path(os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT")
           or Path(os.environ["LOCALAPPDATA"]) / "Android/Sdk")
tools = sdk / "build-tools/36.1.0"
jar = sdk / "platforms/android-36/android.jar"

def run(*args):
    subprocess.run([str(arg) for arg in args], check=True, cwd=out)

##########################################################################

with TemporaryDirectory(dir=out) as folder:
    classes = Path(folder)
    run("javac", "--release", "8", "-classpath", jar, "-d", classes, *src.glob("*.java"))
    run(tools / "d8.bat", "--min-api", 26, "--lib", jar, "--output", out, *classes.rglob("*.class"))
run(tools / "aapt2.exe", "link", "-I", jar, "--manifest", src / "AndroidManifest.xml", "-o", "base.apk")
with zipfile.ZipFile(out / "base.apk", "a", compression=zipfile.ZIP_DEFLATED) as apk:
    apk.write(out / "classes.dex", "classes.dex")
run(tools / "zipalign.exe", "-f", 4, "base.apk", "aligned.apk")
if not (out / "test.jks").exists():
    run("keytool", "-genkeypair", "-keystore", "test.jks", "-alias", "test", "-keyalg", "RSA",
        "-storepass", "android", "-keypass", "android", "-dname", "CN=Test", "-validity", 3650)
run(tools / "apksigner.bat", "sign", "--ks", "test.jks", "--ks-pass", "pass:android",
    "--out", "check.apk", "aligned.apk")
run(tools / "apksigner.bat", "verify", "check.apk")
print(out / "check.apk")
