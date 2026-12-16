# Chuzzle 2 importer

this Android prototype imports the standalone Windows build from SetupChuzzle2.exe or its installed folder. it needs a separate Winlator installation. it contains no game files.

run `python build.py` on Windows with JDK 17 on PATH, Android SDK platform 36 and build tools 36.1.0 under %LOCALAPPDATA%\Android\Sdk. the debug apk is in `.claude/build/chuzzle2.apk`.

select the installer or game folder in Files. the importer checks all 617 files against the included catalog and only publishes a complete copy. to target another verified build, run `python tools/catalog.py "path\to\SetupChuzzle2.exe" "path\to\Chuzzle2"` with 7-Zip on PATH and rebuild.

map `/storage/emulated/0/Android/media/cat.soggy.chuzzle2` to a drive in Winlator. open that drive and run `game\play.bat`. the batch file sets APPDATA so the game can create Chuzzle2 beside game. back up that folder before uninstalling. the open Winlator button opens the container list.

on a Redmi Note 15 with Winlator 11.3, a separate test copy reached the title screen using Vortek and DXVK, then lost the Vulkan device. WineD3D exited during startup. the media drive mapping and gameplay are unverified.
