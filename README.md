# PChuzzle 2!

install the arm64 apk. select SetupChuzzle2.exe or its extracted Windows folder, then tap Play. the included catalog matches the standalone Windows build 1183. all 617 files are verified locally and copied once. the source can then be removed.

the app creates its own Wine environment on first play. it does not need another app or a configured drive. saves are under `Android/media/com.cv.Chuzzle2/Chuzzle2/`. back up this folder before uninstalling. the game files are in the adjacent game folder.

## building

requirements:
- windows with python
- zstandard
- jdk 17
- android sdk platform 36 & build tools 36.1.0
<sup>(in default directory unless you can rebi</sup>. set `APKTOOL_JAR` to apktool 2.11.1. save the [Winlator 11.3 arm64 release](https://github.com/brunodev85/winlator/releases/tag/v11.3.0) as `.claude/runtime.apk` and run `python build.py`. the local debug build is `.claude/build/chuzzle2.apk`. keep its signing key for updates.

the build checks the runtime digest before unpacking, relocates the bundled filesystem, and adds the importer and game launcher. Winlator's target SDK 28 is retained for native executable support. the game itself is not included. for a different non-solid NSIS Deflate release, regenerate the catalog with 7-Zip on PATH using `python tools/catalog.py "path\to\SetupChuzzle2.exe" "path\to\Chuzzle2"`.

on the Redmi Note 15 with Mali-G57, the game can reach the difficulty picker but Vulkan device loss can interrupt the menu or level transition. gameplay and level save reload still need verification.
