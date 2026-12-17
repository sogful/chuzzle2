<p align="center">
<img src="importer/assets/images/title.png" alt="Chuzzle 2">
</p>
<h1 align="center">PChuzzle 2!</h1>

a shim of the windows version of chuzzle 2 for android (arm64)! select the folder containing `Chuzzle2.exe` or the `SetupChuzzle2.exe` installer from [bmt micro](http://www.raptisoft.com/buychuzzle2). the steam version contains drm so it's unfortunately not supported for now.

the android back button sends Escape to the game. use quit on the title screen to save and exit.

before uninstalling the shim, make sure to back up `/Android/media/com.cv.Chuzzle2/Chuzzle2/` to keep your save file.

## building
on windows, install:
- python (with pip)
- jdk 17
- android sdk with platform 36 & build tools 36.1.0<br>
<sup>(set `ANDROID_HOME` if the sdk is outside the default location)</sup>

then:
```powershell
python build.py
```
<sup>(this downloads [winlator 11.3](https://github.com/brunodev85/winlator/releases/tag/v11.3.0), [apktool 2.11.1](https://github.com/iBotPeaches/Apktool/releases/tag/v2.11.1) & debian packages, also installs zstandard & zig if needed)</sup>

the output will be in `/build/chuzzle2.apk`!
