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

def insert(checkout, name, anchor, body, *edits):
    path = checkout / "blink" / name
    original = subprocess.check_output(["git", "show", "HEAD:blink/" + name], cwd=checkout).decode()
    if original.count(anchor) != 1:
        raise ValueError("Unexpected source layout in " + name)
    patched = original.replace(anchor, anchor + body)
    for before, after in edits:
        if patched.count(before) != 1:
            raise ValueError("Unexpected source layout in " + name)
        patched = patched.replace(before, after)
    if path.read_text(encoding="utf-8") not in (original, patched):
        raise ValueError("Local changes to " + name)
    path.write_text(patched, encoding="utf-8")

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
    insert(checkout, "map.c", "  FLAG_stacktop = ScaleAddress(kStackTop);", """
  FLAG_automapstart = kAutomapStart;
  FLAG_automapend = kAutomapEnd;""")
    insert(checkout, "syscall.c", "  addr = ROUNDUP(addr, pagesize);\n  if (addr >= kNullSize) {", """
    if (addr > m->system->brk &&
        FindVirtual(m->system, m->system->brk, addr - m->system->brk) != m->system->brk) {
      addr = m->system->brk;
      want = m->system->brkcur ? m->system->brkcur : addr;
    }""")
    insert(checkout, "memorymalloc.c", "  for (result = virt, end = virt + size;;) {", """
    u8 *batch = 0;""", (
        "            mug = (u8 *)AllocateBig(mugsize, sysprot, mugflags, fd, mugoff);",
        """            if (pagesize == 4096 && !mugskew && !batch) {
              size_t bytes = MIN(end - virt, (512 - ti) * 4096);
              batch = (u8 *)AllocateBig(bytes, sysprot, mugflags, fd, mugoff);
            }
            if (batch) {
              mug = batch;
              batch += 4096;
            } else {
              mug = (u8 *)AllocateBig(mugsize, sysprot, mugflags, fd, mugoff);
            }"""))
    insert(checkout, "machine.c", "static void OpIret(P) {", """
  if (Mode(rde) == XED_MODE_LONG && Rexw(rde) && !m->metal) {
    u64 ip = Pop(A, 0);
    u16 cs = Pop(A, 0);
    u64 flags = Pop(A, 0);
    u64 sp = Pop(A, 0);
    u16 ss = Pop(A, 0);
    if (!cs && m->cs.sel == USER_CS_LINUX && ss == USER_DS_LINUX) cs = m->cs.sel;
    if (cs != m->cs.sel || ss != m->ss.sel || (cs & 3) != 3 ||
        ip >= (1ull << 47) || sp >= (1ull << 47)) {
      OpUdImpl(m);
    }
    ImportFlags(m, (m->flags & ~0x250dd5u) | (flags & 0x250dd5u));
    Put64(m->sp, sp);
    m->ip = ip;
    return;
  }""")
    insert(checkout, "metal.c", "static relegated void SetSegment(P, unsigned sr, u16 sel, bool jumping) {", """
  if (!m->metal && Mode(rde) == XED_MODE_LONG && (sr == SREG_DS || sr == SREG_ES) &&
      (sel == USER_DS_LINUX || sel == 0)) {
    m->seg[sr].sel = sel;
    m->seg[sr].base = 0;
    return;
  }""")
    insert(checkout, "signal.c", "  Write64(sf.uc.rip, m->ip);", """
  Write16(sf.uc.cs, m->cs.sel);
  Write16(sf.uc.ss, m->ss.sel);
  Write16(sf.uc.fs, m->fs.sel);
  Write16(sf.uc.gs, m->gs.sel);""")
    insert(checkout, "xlat.c", "      dst_un->sun_path[n] = 0;", """
      if (!strcmp(dst_un->sun_path, "/tmp/.X11-unix/X0")) {
        strcpy(dst_un->sun_path, "/data/data/com.cv.runtime.check/assets/tmp/.X11-unix/X0");
      }""")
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
                library = deb.extractfile(item).read()
                apk.writestr("assets/usr/lib/x86_64-linux-gnu/" + name, library)
                if name == "libc.so.6":
                    import graphics
                    graphics.package(apk, library)
            elif item.name.endswith("/libc6/copyright"):
                apk.writestr("assets/licenses/libc", deb.extractfile(item).read())
    with (repo / "build/compact/rootfs.tzst").open("rb") as stream:
        with zstandard.ZstdDecompressor().stream_reader(stream) as reader:
            with tarfile.open(fileobj=reader, mode="r|", bufsize=1048576) as root:
                for item in root:
                    name = item.name.removeprefix("./")
                    if not item.isfile() or ".." in Path(name).parts:
                        continue
                    if not name.startswith(("opt/wine/bin/", "opt/wine/share/wine/",
                                            "opt/wine/lib/wine/x86_64-unix/", "opt/wine/lib/wine/x86_64-windows/")):
                        if name != "usr/lib/x86_64-linux-gnu/libgcc_s.so.1":
                            continue
                    data = root.extractfile(item).read()
                    data = data.replace(b"/data/data/com.cv.Chuzzle2/fs/rootfs", b"/data/data/com.cv.runtime.check/root")
                    apk.writestr("assets/" + name, data)

##########################################################################

    with (repo / "build/compact/container_pattern.tzst").open("rb") as stream:
        with zstandard.ZstdDecompressor().stream_reader(stream) as reader:
            with tarfile.open(fileobj=reader, mode="r|") as root:
                for item in root:
                    name = item.name.removeprefix("./")
                    if name in (".wine/system.reg", ".wine/user.reg", ".wine/userdef.reg"):
                        apk.writestr("assets/" + name, root.extractfile(item).read())

def display(apk):
    import xlibs
    source = out / "Winlator_7.1.apk"
    if not source.exists():
        url = "https://github.com/brunodev85/winlator/releases/download/v7.1.0/Winlator_7.1.apk"
        urllib.request.urlretrieve(url, source)
    with source.open("rb") as stream:
        checksum = hashlib.file_digest(stream, "sha256").hexdigest()
    if checksum != "1ad83d81f625be6c60d3e18f9127af2e08728e800f6c399282e1c97d547ac0f1":
        raise ValueError("Unexpected X server package")
    apk.write(src / "Winlator.LICENSE", "assets/licenses/winlator")
    with zipfile.ZipFile(source) as archive:
        for name in ("classes.dex", "lib/armeabi-v7a/libwinlator.so", "lib/armeabi-v7a/libopenxr_loader.so"):
            apk.writestr(name, archive.read(name))
        for name in archive.namelist():
            if name.startswith("res/"):
                apk.writestr(name, archive.read(name))
        apk.writestr("resources.arsc", archive.read("resources.arsc"), compress_type=zipfile.ZIP_STORED)
    jar = sdk / "platforms/android-36/android.jar"
    run("javac", "--release", 8, "-classpath", jar, "-d", out, src / "screen.java")
    run(tools / "d8.bat", "--min-api", 26, "--lib", jar, "--output", out, out / "com/cv/runtime/check/screen.class")
    apk.write(out / "classes.dex", "classes2.dex")
    for file in xlibs.stage().iterdir():
        apk.write(file, "assets/usr/lib/x86_64-linux-gnu/" + file.name)
    for file in xlibs.licenses.iterdir():
        apk.write(file, "assets/licenses/" + file.name)

def package():
    run(tools / "aapt2.exe", "link", "-I", sdk / "platforms/android-36/android.jar",
        "--manifest", src / "AndroidManifest.xml", "-o", "manifest.apk")
    with zipfile.ZipFile(out / "base.apk", "w", compression=zipfile.ZIP_DEFLATED) as apk:
        with zipfile.ZipFile(out / "manifest.apk") as manifest:
            apk.writestr("AndroidManifest.xml", manifest.read("AndroidManifest.xml"))
        apk.write(out / "blink-arm", "lib/armeabi-v7a/libguest.so")
        apk.write(out / "blink/LICENSE", "assets/licenses/blink")
        apk.write(out / "memory", "assets/memory")
        display(apk)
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

