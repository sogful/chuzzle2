from check import adb, apk, inside, package
import tarfile
import sys
import time

def stage():
    sys.path.insert(0, str(apk.parents[1] / "python"))
    import zstandard
    archive = apk.parents[1] / "compact/dxvk-1.10.3.tzst"
    target = apk.with_name("dxvk.tar")
    pending = {"system32/d3d11.dll", "system32/dxgi.dll"}
    with archive.open("rb") as stream, tarfile.open(target, "w") as output:
        with zstandard.ZstdDecompressor().stream_reader(stream) as reader:
            with tarfile.open(fileobj=reader, mode="r|") as files:
                for item in files:
                    name = item.name.removeprefix("./")
                    if name in pending and item.isfile():
                        pending.remove(name)
                        item.name = name.split("/")[-1]
                        output.addfile(item, files.extractfile(item))
    if pending:
        sys.exit("Missing DXVK libraries")
    remote = "/sdcard/Android/media/" + package + "/dxvk.tar"
    adb("shell", "mkdir -p /sdcard/Android/media/" + package)
    adb("push", str(target), remote)
    adb("shell", "cat " + remote + " | run-as " + package + " tar -xf - -C assets/game")

##########################################################################

if len(sys.argv) not in (2, 3) or (len(sys.argv) == 3 and sys.argv[2] not in ("--frame", "--dxvk")):
    sys.exit("Supply the Android device serial after running check.py and optionally --frame or --dxvk")

frame = "--frame" in sys.argv
dxvk = "--dxvk" in sys.argv
if not frame:
    inside("mkdir -p assets/game")
    adb("shell", "cd /sdcard/Android/media/com.cv.Chuzzle2/game && "
        "tar -cf - . | run-as " + package + " tar -xf - -C assets/game")

    if dxvk:
        stage()

adb("shell", "am", "start", "-W", "-n", package + "/.screen")
for attempt in range(30):
    if inside("test -S assets/tmp/.X11-unix/X0 && echo ready || echo waiting") == "ready":
        break
    time.sleep(0.2)
else:
    sys.exit("The X server did not start")

environment = """
cd assets
export DISPLAY=:0 HOME=$PWD BLINK_OVERLAYS=$PWD: LD_LIBRARY_PATH=$PWD/vulkan:/usr/lib/x86_64-linux-gnu
export LP_NUM_THREADS=2 GALLIUM_OVERRIDE_CPU_CAPS=sse2 MESA_SHADER_CACHE_DISABLE=true
export VK_DRIVER_FILES=$PWD/vulkan/icd.json VK_ICD_FILENAMES=$PWD/vulkan/icd.json XDG_RUNTIME_DIR=$PWD/tmp
"""

if frame:
    result = inside(environment + """
export LD_BIND_NOW=1
chmod 700 vulkan/frame
timeout -s KILL 120 ../lib/libguest.so ./vulkan/frame
""")
    print(result)
    sys.exit(0 if "presented" in result.splitlines() else 1)

environment += "export backend=" + ("n" if dxvk else "b") + "\n"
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
export WINEDLLOVERRIDES="wineboot.exe,services.exe=d;dxgi,d3d11=$backend" WINEDEBUG=+x11drv,+winediag
if [ "$backend" = b ]; then export WINE_D3D_CONFIG=renderer=vulkan; fi
runner=$PWD/../lib/libguest.so
$runner /opt/wine/bin/wineserver -f </dev/null >server.log 2>&1 &
server=$!
trap 'kill "$server" 2>/dev/null || true' EXIT
sleep 1
cd game
status=0
timeout -s KILL 215 "$runner" /opt/wine/bin/wine Chuzzle2.exe </dev/null >../game.log 2>&1 || status=$?
echo result=$status
grep -E 'err:|failed|could not|[Uu]nhandled|[Mm]issing|cannot find' ../game.log | tail -15
"""))
