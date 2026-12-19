from check import adb, inside, package
import sys
import time

if len(sys.argv) not in (2, 3) or (len(sys.argv) == 3 and sys.argv[2] != "--frame"):
    sys.exit("Supply the Android device serial after running check.py and optionally --frame")

frame = len(sys.argv) == 3
if not frame:
    inside("mkdir -p assets/game")
    adb("shell", "cd /sdcard/Android/media/com.cv.Chuzzle2/game && "
        "tar -cf - . | run-as " + package + " tar -xf - -C assets/game")

adb("shell", "am", "start", "-W", "-n", package + "/.screen")
for attempt in range(30):
    if inside("test -S assets/tmp/.X11-unix/X0 && echo ready || echo waiting") == "ready":
        break
    time.sleep(0.2)
else:
    sys.exit("The X server did not start")

environment = """
cd assets
export DISPLAY=:0 HOME=$PWD BLINK_OVERLAYS=$PWD: LD_LIBRARY_PATH=$PWD/swift:/usr/lib/x86_64-linux-gnu
export VK_DRIVER_FILES=$PWD/swift/icd.json VK_ICD_FILENAMES=$PWD/swift/icd.json XDG_RUNTIME_DIR=$PWD/tmp
"""

if frame:
    result = inside(environment + """
chmod 700 swift/frame
timeout -s KILL 30 ../lib/libguest.so ./swift/frame
""")
    print(result)
    sys.exit(0 if "presented" in result.splitlines() else 1)

print(inside(environment + """
cd .wine/drive_c/windows/system32
for file in *.dll; do
    upper=$(echo "${file%.dll}" | tr '[:lower:]' '[:upper:]').dll
    if [ ! -e "$upper" ]; then
        ln -s "$file" "$upper"
    fi
done
cd ../../../..
export DISPLAY=:0 FONTCONFIG_FILE=$PWD/fonts.conf
echo "<fontconfig><dir>$PWD/opt/wine/share/wine/fonts</dir><cachedir>$PWD/tmp</cachedir></fontconfig>" >fonts.conf
export WINEDLLPATH=$PWD/opt/wine/lib/wine WINEPREFIX=$PWD/.wine TMPDIR=$PWD/tmp
export WINESERVER=$PWD/opt/wine/bin/wineserver WINELOADER=$PWD/opt/wine/bin/wine
export WINEDLLOVERRIDES='wineboot.exe,services.exe=d;dxgi,d3d11=b' WINE_D3D_CONFIG=renderer=vulkan WINEDEBUG=+x11drv,+winediag
runner=$PWD/../lib/libguest.so
$runner /opt/wine/bin/wineserver -f </dev/null >server.log 2>&1 &
server=$!
trap 'kill "$server" 2>/dev/null || true' EXIT
sleep 1
cd game
status=0
timeout -s KILL 90 "$runner" /opt/wine/bin/wine Chuzzle2.exe </dev/null >../game.log 2>&1 || status=$?
echo result=$status
grep -E 'err:|failed|could not|[Uu]nhandled|[Mm]issing|cannot find' ../game.log | tail -15
"""))
