from check import adb, inside, package
import sys

if len(sys.argv) != 2:
    sys.exit("Supply the Android device serial after running check.py")

inside("mkdir -p assets/game")
adb("shell", "cd /sdcard/Android/media/com.cv.Chuzzle2/game && "
    "tar -cf - . | run-as " + package + " tar -xf - -C assets/game")

print(inside("""
cd assets/.wine/drive_c/windows/system32
for file in *.dll; do
    upper=$(echo "${file%.dll}" | tr '[:lower:]' '[:upper:]').dll
    if [ ! -e "$upper" ]; then
        ln -s "$file" "$upper"
    fi
done
cd ../../../..
export HOME=$PWD BLINK_OVERLAYS=$PWD: LD_LIBRARY_PATH=/usr/lib/x86_64-linux-gnu
export WINEDLLPATH=$PWD/opt/wine/lib/wine WINEPREFIX=$PWD/.wine TMPDIR=$PWD/tmp
export WINESERVER=$PWD/opt/wine/bin/wineserver WINELOADER=$PWD/opt/wine/bin/wine
export WINEDLLOVERRIDES='wineboot.exe,services.exe,explorer.exe=d' WINEDEBUG=+module
runner=$PWD/../lib/libguest.so
$runner /opt/wine/bin/wineserver -f </dev/null >server.log 2>&1 &
server=$!
trap 'kill "$server" 2>/dev/null || true' EXIT
sleep 1
cd game
status=0
timeout -s KILL 75 "$runner" /opt/wine/bin/wine Chuzzle2.exe </dev/null >../game.log 2>&1 || status=$?
echo result=$status
grep -E 'err:|failed|could not|[Uu]nhandled|[Mm]issing|cannot find' ../game.log | tail -15
"""))
