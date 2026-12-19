# android media check

build with the same JDK and Android SDK as the app. run from the repository root in PowerShell with a connected test device. set the device serial first.

```powershell
python tools/probe/build.py
$serial = "your-device-serial"
$jar = "/data/local/tmp/cvprobe-$([guid]::NewGuid().ToString('N')).jar"
adb -s $serial push build/probe/probe.jar $jar
adb -s $serial shell chmod 444 $jar
foreach ($bits in 32, 64) {
    $runner = "/system/bin/app_process$bits"
    adb -s $serial shell "test -x $runner"
    if ($LASTEXITCODE -eq 0) {
        adb -s $serial shell "CLASSPATH=$jar $runner /system/bin com.cv.probe.probe /sdcard/Android/media/com.cv.Chuzzle2/game"
    }
}
```

the check reads the imported directory without launching the game. it uploads one decoded image at a time to an offscreen GLES 2 context. total bytes count all bitmap allocations across the scan, not peak memory. audio checks cover decoder availability and the first compressed packet of each Ogg track. they do not test playback. the small diagnostic jar stays in the device's temporary directory.
