import json
from pathlib import Path
import tarfile
import zipfile
import zstandard

modules = set("""
actxprxy.dll advapi32.dll api-ms-win-core-winrt-l1-1-0.dll apisetschema.dll avicap32.dll
avrt.dll bcrypt.dll bcryptprimitives.dll cfgmgr32.dll clbcatq.dll cmd.exe combase.dll
comctl32.dll comdlg32.dll coml2.dll compstui.dll concrt140.dll conhost.exe crtbase.dll
crypt32.dll cryptbase.dll cryptnet.dll cryptsp.dll cryptui.dll d2d1.dll d3d11.dll
d3dcompiler_47.dll dbghelp.dll ddraw.dll devenum.dll dhcpcsvc.dll dinput.dll dinput8.dll
dnsapi.dll dsdmo.dll dsound.dll dwmapi.dll dwrite.dll dxgi.dll dxva2.dll explorer.exe gdi32.dll
gdiplus.dll glu32.dll hid.dll hidclass.sys hidparse.sys imagehlp.dll imm32.dll iphlpapi.dll
kerberos.dll kernel32.dll kernelbase.dll ktmw32.dll midimap.dll mmdevapi.dll mountmgr.sys
mpr.dll msacm32.dll msacm32.drv mscoree.dll msdmo.dll msimg32.dll msv1_0.dll msvcp100.dll
msvcp140.dll msvcp_win.dll msvcr100.dll msvcrt.dll mswsock.dll msxml3.dll msxml6.dll ncrypt.dll
ndis.sys netapi32.dll netbios.dll netutils.dll normaliz.dll nsi.dll nsiproxy.sys ntdll.dll
ntoskrnl.exe ole32.dll oleacc.dll oleaut32.dll olepro32.dll opengl32.dll pathcch.dll pdh.dll
plugplay.exe powrprof.dll propsys.dll psapi.dll quartz.dll qwave.dll rasapi32.dll reg.exe
regedit.exe regsvr32.exe rpcns4.dll rpcproxy.dll rpcrt4.dll rpcss.exe rsaenh.dll rundll32.exe
schannel.dll sechost.dll secur32.dll services.exe setupapi.dll shcore.dll shdocvw.dll
shell32.dll shfolder.dll shlwapi.dll start.exe svchost.exe ucrtbase.dll udev.sys
uiautomationcore.dll urlmon.dll user32.dll userenv.dll usp10.dll uxtheme.dll vcomp140.dll
vcruntime140.dll vcruntime140_1.dll version.dll vulkan-1.dll wbemcomn.dll wbemdisp.dll
wbemprox.dll wevtapi.dll wevtfwd.dll win32s16.dll win32u.dll winbrand.dll
windows.globalization.dll windows.storage.dll windowscodecs.dll winealsa.drv wineboot.exe
winebus.sys winecfg.exe wined3d.dll winedevice.exe winegstreamer.dll winehid.sys winemac.drv
winemapi.dll winemenu.exe winemenubuilder.exe winemount.sys winepulse.drv wineusb.sys
winevulkan.dll winex11.drv winexinput.sys winhttp.dll wininet.dll wininit.exe winmm.dll
winmmbase.dll winspool.drv winsta.dll wintrust.dll winusb.dll wlanapi.dll wldap32.dll wmilib.sys
wmiutils.dll wmvcore.dll wow64.dll wow64con.dll wow64cpu.dll wow64win.dll ws2_32.dll wsock32.dll
wtsapi32.dll xaudio2_7.dll xinput1_3.dll xinput1_4.dll xinput9_1_0.dll
""".split())

##########################################################################

def keep(archive, path):
    leaf = path.rsplit("/", 1)[-1]
    if archive == "rootfs":
        if path.startswith("opt/wine/lib/wine/x86_64-windows/"):
            return leaf in modules or leaf.endswith(".sys")
        if path.startswith("opt/wine/bin/"):
            return leaf in ("wine", "wineserver")
        return not path.startswith(("opt/wine/lib/wine/i386-windows/", "usr/share/i18n/",
                                    "usr/lib/gconv/", "usr/lib/gstreamer-1.0/",
                                    "usr/lib/locale/pt_BR.", "usr/lib/locale/ru_RU."))
    if archive == "container_pattern":
        if "/winsxs/" in path:
            return "amd64_microsoft.windows.common-controls" in path
        return "/syswow64/" not in path and "/resources/themes/" not in path
    if archive == "rootfs_patches":
        return not path.startswith("opt/apps/") and "/syswow64/" not in path
    if archive.startswith("dxvk-"):
        return path in ("system32/d3d11.dll", "system32/dxgi.dll")
    if archive.startswith(("d8vk-", "vkd3d-")):
        return False
    return True


def filter_archive(source, dest):
    if dest.exists() and dest.stat().st_mtime > max(source.stat().st_mtime, Path(__file__).stat().st_mtime):
        return
    stage = dest.with_suffix(".part")
    with source.open("rb") as src, stage.open("wb") as dst:
        with zstandard.ZstdDecompressor().stream_reader(src) as raw, zstandard.ZstdCompressor(level=8).stream_writer(dst) as packed:
            with tarfile.open(fileobj=raw, mode="r|", bufsize=1048576) as old, tarfile.open(fileobj=packed, mode="w|") as new:
                for member in old:
                    name = member.name.removeprefix("./")
                    if member.isdir() or keep(source.stem, name):
                        new.addfile(member, old.extractfile(member) if member.isfile() else None)
    stage.replace(dest)


def prepare(folder, dest):
    dest.mkdir(parents=True, exist_ok=True)
    assets = folder / "assets"
    for source in assets.rglob("*.tzst"):
        if source.stem.startswith(("rootfs", "container_pattern", "dxvk-", "vkd3d-", "d8vk-")):
            filter_archive(source, dest / source.name)


def package(base, output, folder):
    dest = base.parent / "compact"
    prepare(folder, dest)
    with zipfile.ZipFile(base) as original, zipfile.ZipFile(output, "w") as target:
        for entry in original.infolist():
            name = entry.filename
            if name.startswith(("assets/wincomponents/", "assets/graphics_driver/turnip-",
                                "assets/graphics_driver/zink-", "assets/dxwrapper/d7vk-",
                                "assets/dxwrapper/cnc-ddraw-")) and not name.endswith(".json"):
                continue
            if name == "assets/common_dlls.json":
                target.writestr(entry, json.dumps({"system32": [], "syswow64": []}))
            elif name.startswith("assets/") and (dest / Path(name).name).is_file():
                target.write(dest / Path(name).name, name)
            else:
                target.writestr(entry, original.read(entry))
