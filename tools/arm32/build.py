from pathlib import Path
import hashlib
import os

import subprocess
import sys
import tarfile
import urllib.request
import zipfile

src = Path(__file__).resolve().parent
repo = src.parents[1]
out = repo / "build/arm32"
out.mkdir(exist_ok=True, parents=True)
sdk = Path(os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT")
           or Path(os.environ["LOCALAPPDATA"]) / "Android/Sdk")
tools = sdk / "build-tools/36.1.0"
revision = "3d3a07397852136ed24ca39e2b88838f7a2ca979"
libc = "libc6_2.41-12+deb13u5_amd64.deb"
digest = "b59b0625cd1a791375d40dab23a4d5d3d0641e3d0a773501becdc3725b7f99cf"

def run(*args, cwd=out):
    subprocess.run([str(arg) for arg in args], cwd=cwd, check=True)

##########################################################################

def compiler():
    zig = Path(os.environ.get("ZIG", out / "python/ziglang/zig.exe"))
    if not zig.exists():
        run(sys.executable, "-m", "pip", "install", "--target", out / "python", "ziglang==0.13.0")
    os.environ["ZIG_GLOBAL_CACHE_DIR"] = str(out / "global")
    os.environ["ZIG_LOCAL_CACHE_DIR"] = str(out / "local")
    return zig

def interpreter(zig):
    checkout = out / "blink"
    if not (checkout / ".git").exists():
        run("git", "init", checkout)
    if not (checkout / "config.h.in").exists():
        run("git", "fetch", "--depth=1", "https://github.com/jart/blink.git", revision, cwd=checkout)
        run("git", "checkout", "--detach", revision, cwd=checkout)
    head = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=checkout, text=True).strip()
    if head != revision:
        raise ValueError("Unexpected Blink checkout")
    modrm = checkout / "blink/modrm.h"
    header = subprocess.check_output(["git", "show", "HEAD:blink/modrm.h"], cwd=checkout)
    fixed = header.replace(b" returnsaligned((16))", b"").replace(b" returnsaligned((8))", b"")
    if modrm.read_bytes().replace(b"\r\n", b"\n") not in (header, fixed):
        raise ValueError("Local changes to modrm.h")
    modrm.write_bytes(fixed)
    features = """
    FORK SYNC DUP3 PIPE2 WAIT4 PREADV MKFIFO WCWIDTH SYSINFO FEXECVE SCHED_H
    MEMCCPY SEEKDIR MKFIFOAT REALPATH SETREUID FDATASYNC STRCHRNUL VASPRINTF
    SETRESUID GETRANDOM SETGROUPS GETENTROPY MAP_SHARED SENDTO_ZERO SIOCGIFCONF
    F_GETOWN_EX DEV_URANDOM SCHED_YIELD EPOLL_PWAIT1 GETDOMAINNAME MAP_ANONYMOUS
    CLOCK_SETTIME SYS_GETRANDOM SCM_CREDENTIALS STRUCT_TIMEZONE SCHED_GETAFFINITY
    PTHREAD_PROCESS_SHARED SYS_MOUNT_H PTHREAD_SETCANCELSTATE SOCKATMARK
    SCHED_GETCPU FMA FMAF
    """.split()
    config = (checkout / "config.h.in").read_text(encoding="utf-8")
    for option in ["HAVE_" + name for name in features] + ["DISABLE_JIT"]:
        config = config.replace("// #define " + option + "\n", "#define " + option + "\n")
    for key, value in {"BUILD_MODE": "rel", "BUILD_TOOLCHAIN": "zig-0.13.0", "BLINK_GITSHA": revision,
                       "BLINK_COMMITS": "shallow", "CONFIG_ARGUMENTS": "--disable-jit", "BLINK_UNAME_V": "SMP"}.items():
        config += f'#define {key} "{value}"\n'
    (out / "config.h").write_text(config, encoding="utf-8")
    excluded = {"blinkenlights.c", "compress.c", "oneoff.c"}
    files = sorted(p.relative_to(checkout).as_posix() for p in (checkout / "blink").glob("*.c")
                   if p.name not in excluded)
    run(zig, "cc", "-target", "arm-linux-musleabihf", "-mcpu=cortex_a7", "-static", "-O2", "-s",
        "-fno-strict-aliasing", "-ffunction-sections", "-fdata-sections", "-fno-unwind-tables",
        "-fno-asynchronous-unwind-tables", "-iquote", "..", "-iquote", ".", "-D_FILE_OFFSET_BITS=64",
        "-D_GNU_SOURCE", "-D_DEFAULT_SOURCE", "-DNDEBUG", "-DMUSL_CROSS_MAKE", *files,
        "-Wl,--gc-sections", "-Wl,--image-base=0x23000000", "-o", out / "blink-arm", cwd=checkout)

##########################################################################

def libraries(apk):
    sys.path.insert(0, str(repo))
    sys.path.insert(0, str(repo / "build/python"))
    import zstandard
    from tools.renderer import payload
    archive = out / libc
    if not archive.exists():
        url = "https://deb.debian.org/debian/pool/main/g/glibc/" + libc
        with urllib.request.urlopen(url, timeout=90) as response:
            data = response.read()
        if hashlib.sha256(data).hexdigest() != digest:
            raise ValueError("Unexpected libc download")
        archive.write_bytes(data)
    data = archive.read_bytes()
    if hashlib.sha256(data).hexdigest() != digest:
        raise ValueError("Unexpected libc package")
    with tarfile.open(fileobj=payload(data)) as deb:
        for item in deb:
            name = Path(item.name).name
            if not item.isfile():
                continue
            if name == "ld-linux-x86-64.so.2":
                apk.writestr("assets/lib64/" + name, deb.extractfile(item).read())
            elif name in ("libc.so.6", "libm.so.6", "libdl.so.2", "libpthread.so.0", "librt.so.1"):
                apk.writestr("assets/usr/lib/x86_64-linux-gnu/" + name, deb.extractfile(item).read())
            elif item.name.endswith("/libc6/copyright"):
                apk.writestr("assets/licenses/libc", deb.extractfile(item).read())
    with (repo / "build/compact/rootfs.tzst").open("rb") as stream:
        with zstandard.ZstdDecompressor().stream_reader(stream) as reader:
            with tarfile.open(fileobj=reader, mode="r|", bufsize=1048576) as root:
                for item in root:
                    name = item.name.removeprefix("./")
                    if not item.isfile() or name not in (
                        "opt/wine/bin/wine", "opt/wine/bin/wineserver",
                        "opt/wine/lib/wine/x86_64-unix/ntdll.so", "opt/wine/lib/wine/x86_64-unix/wine",
                        "opt/wine/lib/wine/x86_64-unix/wine-preloader", "opt/wine/lib/wine/x86_64-windows/ntdll.dll",
                        "usr/lib/x86_64-linux-gnu/libgcc_s.so.1"):
                        continue
                    data = root.extractfile(item).read()
                    data = data.replace(b"/data/data/com.cv.Chuzzle2/fs/rootfs", b"/data/data/com.cv.runtime.check/root")
                    apk.writestr("assets/" + name, data)

##########################################################################

def package():
    run(tools / "aapt2.exe", "link", "-I", sdk / "platforms/android-36/android.jar",
        "--manifest", src / "AndroidManifest.xml", "-o", "base.apk")
    with zipfile.ZipFile(out / "base.apk", "a", compression=zipfile.ZIP_DEFLATED) as apk:
        apk.write(out / "blink-arm", "lib/armeabi-v7a/libguest.so")
        apk.write(out / "blink/LICENSE", "assets/licenses/blink")
        apk.write(out / "memory", "assets/memory")
        libraries(apk)
    run(tools / "zipalign.exe", "-f", 4, "base.apk", "aligned.apk")
    if not (out / "debug.jks").exists():
        run("keytool", "-genkeypair", "-keystore", "debug.jks", "-alias", "test", "-keyalg", "RSA",
            "-storepass", "android", "-keypass", "android", "-dname", "CN=Test", "-validity", 3650)
    run(tools / "apksigner.bat", "sign", "--ks", out / "debug.jks", "--ks-pass", "pass:android",
        "--out", "guest.apk", "aligned.apk")
    run(tools / "apksigner.bat", "verify", "guest.apk")
    print(out / "guest.apk")

if __name__ == "__main__":
    zig = compiler()
    interpreter(zig)
    run(zig, "cc", "-target", "x86_64-linux-musl", "-nostdlib", "-static", "-s", "-o", "memory", src / "memory.S")
    package()

