from pathlib import Path
import shlex
import subprocess
import sys

package = "com.cv.runtime.check"
apk = Path(__file__).resolve().parents[2] / "build/arm32/guest.apk"

def adb(*args):
    return subprocess.check_output(["adb", "-s", sys.argv[1], *args], timeout=110, text=True).strip()

def inside(cmd):
    return adb("shell", "run-as " + package + " sh -c " + shlex.quote("set -e\n" + cmd))

def check(command, expected):
    result = inside("""
cd assets
export HOME=$PWD BLINK_OVERLAYS=$PWD: LD_LIBRARY_PATH=/usr/lib/x86_64-linux-gnu
export WINEDLLPATH=$PWD/opt/wine/lib/wine WINEPREFIX=$PWD/.wine TMPDIR=$PWD/tmp
export WINESERVER=$PWD/opt/wine/bin/wineserver WINELOADER=$PWD/opt/wine/bin/wine
export WINEDLLOVERRIDES='wineboot.exe,services.exe,explorer.exe=d' WINEDEBUG=-all
runner=$PWD/../lib/libguest.so
""" + command)
    print(result)
    if expected not in result.splitlines() and not result.startswith(expected):
        raise RuntimeError("Unexpected output from " + command)

##########################################################################

if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit("Supply the Android device serial")
    print(adb("install", "--no-incremental", "-r", str(apk)))
    path = adb("shell", "pm path " + package).removeprefix("package:")
    if not path.endswith("/base.apk"):
        raise RuntimeError("Could not find the installed test package")
    inside("unzip -oq " + shlex.quote(path) + " 'assets/*'\n" + """
ln -sfn assets root
cd assets
chmod 700 memory lib64/* opt/wine/bin/* opt/wine/lib/wine/x86_64-unix/*
mkdir -p tmp .wine/drive_c/windows/system32 .wine/dosdevices usr/share/wine usr/local/share/wine
ln -sfn ../drive_c .wine/dosdevices/c:
ln -sfn ../.. .wine/dosdevices/z:
ln -sfn "$PWD/opt/wine/share/wine/nls" usr/share/wine/nls
ln -sfn "$PWD/opt/wine/share/wine/nls" usr/local/share/wine/nls
cp opt/wine/lib/wine/x86_64-windows/* .wine/drive_c/windows/system32/
""")
    check("$runner -m ./memory", "x86-64 guest passed")
    check("$runner /opt/wine/bin/wineserver --version 2>&1", "Wine ")
    check("$runner /opt/wine/bin/wine --version 2>&1", "wine-")
    check("""
$runner /opt/wine/bin/wineserver -f </dev/null >server.log 2>&1 &
server=$!
trap 'kill "$server" 2>/dev/null || true' EXIT
sleep 1
timeout -s KILL 85 "$runner" /opt/wine/bin/wine cmd.exe /c echo guest-ok
""", "guest-ok")

