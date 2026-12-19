# android media check

build the standalone test app with the same SDK and JDK as the shim. the app uses generated graphics and a quiet tone. it has no storage permissions and runs independently of the installed game.

```powershell
python tools/native/build.py
$serial = "your-device-serial"
adb -s $serial install -r build/native/check.apk
adb -s $serial shell getprop ro.product.cpu.abilist
```

open media check to test taps and drags. the overlay measures render callbacks in two-second windows. p95 is the 95th percentile interval between callbacks. these timings exclude display presentation and game logic.

to test a short Ogg effect, put your sample at files/test.ogg in the debug app's private directory. the test falls back to a generated tone if the file is missing or decoding fails.

run each supported architecture on an unlocked test device. the offscreen check compares pixels after drawing 2,051 sprites. the activity check sends a drag across the view and prints the process architecture. inspect the log for audio, touch coordinates and timing.

```powershell
$apk = (adb -s $serial shell pm path com.cv.media.check).Trim().Substring(8)
foreach ($bits in 32, 64) {
    $runner = "/system/bin/app_process$bits"
    adb -s $serial shell "test -x $runner"
    if ($LASTEXITCODE -eq 0) {
        adb -s $serial shell "CLASSPATH=$apk $runner /system/bin com.cv.media.verify"
    }
}
foreach ($abi in (adb -s $serial shell getprop ro.product.cpu.abilist).Trim().Split(",")) {
    if ($abi -in "armeabi-v7a", "arm64-v8a") {
        adb -s $serial shell am instrument -w --abi $abi com.cv.media.check/com.cv.media.exercise
    }
}
adb -s $serial logcat -d -s cvmedia:I
```
