import os
from pathlib import Path
import subprocess

sdk = Path(os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT")
           or Path(os.environ["LOCALAPPDATA"]) / "Android/Sdk")
jar = sdk / "platforms/android-36/android.jar"
out = Path(__file__).resolve().parents[2] / "build/probe"
out.mkdir(parents=True, exist_ok=True)
subprocess.run(["javac", "--release", "8", "-classpath", jar, "-d", out,
                Path(__file__).with_name("probe.java")], check=True)
subprocess.run([sdk / "build-tools/36.1.0/d8.bat", "--lib", jar, "--min-api", "26",
                "--output", out / "probe.jar", out / "com/cv/probe/probe.class"], check=True)
print(out / "probe.jar")
