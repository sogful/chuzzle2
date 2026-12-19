from pathlib import Path
import shlex
import subprocess
import sys

package = "com.cv.runtime.check"
apk = Path(__file__).resolve().parents[2] / "build/arm32/guest.apk"

def adb(*args):
    return subprocess.check_output(["adb", "-s", sys.argv[1], *args], timeout=90, text=True).strip()

def inside(cmd):
    return adb("shell", "run-as " + package + " sh -c " + shlex.quote(cmd))

def check(command, expected):
    result = inside("cd assets && export HOME=$PWD BLINK_OVERLAYS=$PWD: "
                    "LD_LIBRARY_PATH=/usr/lib/x86_64-linux-gnu WINEDLLPATH=$PWD/opt/wine/lib/wine "
                    "&& timeout -s KILL 15 ../lib/libguest.so " + command)
    print(result)
    if expected not in result:
        raise RuntimeError("Unexpected output from " + command)

##########################################################################

if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit("Supply the Android device serial")
    print(adb("install", "--no-incremental", "-r", str(apk)))
    path = adb("shell", "pm path " + package).removeprefix("package:")
    if not path.endswith("/base.apk"):
        raise RuntimeError("Could not find the installed test package")
    inside("unzip -oq " + shlex.quote(path) + " 'assets/*' && chmod 700 assets/memory "
           "assets/lib64/* assets/opt/wine/bin/* assets/opt/wine/lib/wine/x86_64-unix/*")
    check("-m ./memory", "x86-64 guest passed")
    check("/opt/wine/bin/wineserver --version", "Wine ")
    check("/opt/wine/bin/wine --version", "wine-")
