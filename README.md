<p align="center">
<img src="importer/assets/images/title.png" alt="Chuzzle 2">
</p>
<h1 align="center">PChuzzle 2!</h1>

play the Windows version of Chuzzle 2 on an arm64 Android device. install the apk and select your copy of `SetupChuzzle2.exe` or the folder containing `Chuzzle2.exe`. the importer checks and copies the files once. the game needs no separate Winlator installation.

the importer supports the standalone Windows build 1183. back up `/Android/media/com.cv.Chuzzle2/Chuzzle2/` before uninstalling.

## building

on Windows, install Python with pip, JDK 17 and the Android SDK with platform 36 and build tools 36.1.0. set `ANDROID_HOME` if the sdk is outside its default location.

```powershell
python build.py
```

the first build downloads [Winlator 11.3](https://github.com/brunodev85/winlator/releases/tag/v11.3.0) and [Apktool 2.11.1](https://github.com/iBotPeaches/Apktool/releases/tag/v2.11.1), checks both downloads and installs zstandard locally if needed. install `build/chuzzle2.apk`. keep `build/debug.jks` for future updates.

to generate a catalog for a different non-solid NSIS Deflate release, put 7-Zip on PATH and run `python tools/catalog.py "path\to\SetupChuzzle2.exe" "path\to\Chuzzle2"` before building.

## compatibility

on the Redmi Note 15 with Mali-G57, Vulkan device loss can interrupt the menu or level transition.
