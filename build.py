import os
from pathlib import Path
import subprocess

root = Path(__file__).resolve().parent
os.chdir(root)
sdk = Path(os.environ["LOCALAPPDATA"]) / "Android/Sdk"
tools = sdk / "build-tools/36.1.0"
jar = sdk / "platforms/android-36/android.jar"
out = Path(".claude/build")
classes = out / "classes"
classes.mkdir(parents=True, exist_ok=True)
jdk = Path(subprocess.check_output(["where.exe", "javac"], text=True).splitlines()[0]).parent
os.environ["JAVA_HOME"] = str(jdk.parent)
os.environ["PATH"] = str(jdk) + os.pathsep + os.environ["PATH"]

##########################################################################

def run(*args):
    subprocess.run(list(map(str, args)), check=True)

run("javac", "-source", "8", "-target", "8", "-classpath", jar, "-d", classes, *Path("src").rglob("*.java"))
run(tools / "d8.bat", "--lib", jar, "--min-api", 26, "--output", out, *classes.rglob("*.class"))
run(tools / "aapt.exe", "package", "-f", "-M", "AndroidManifest.xml", "-A", "assets", "-I", jar, "-F", out / "base.apk")
import zipfile
with zipfile.ZipFile(out / "base.apk", "a") as package:
    package.write(out / "classes.dex", "classes.dex")
run(tools / "zipalign.exe", "-f", "4", out / "base.apk", out / "aligned.apk")
key = out / "debug.jks"
if not key.exists():
    run("keytool", "-genkeypair", "-keystore", key, "-alias", "dev", "-keyalg", "RSA",
        "-storepass", "android", "-keypass", "android", "-dname", "CN=Debug", "-validity", 3650)
run(tools / "apksigner.bat", "sign", "--ks", key, "--ks-pass", "pass:android", "--out", out / "chuzzle2.apk", out / "aligned.apk")
run(tools / "apksigner.bat", "verify", out / "chuzzle2.apk")
