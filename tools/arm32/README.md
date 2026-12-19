# ARM32 runtime check

run the main build first to prepare the Wine files. this experiment builds a separate debug package with [Blink](https://github.com/jart/blink), x86-64 glibc and Wine. it does not include game files.

```powershell
python tools/arm32/build.py
python tools/arm32/check.py DEVICE_SERIAL
```

the second command installs com.cv.runtime.check on an ARM32-capable Android device. it checks guest memory above 4gb, SSE2, the Wine loader and server, then runs a Windows console command. success ends with guest-ok. the package has no launcher activity. remove it after testing.

the interpreter runs without a JIT. its experimental Wine compatibility changes cover unaligned vector operands, flat data segments and same-privilege returns. the console check disables startup services. it does not test graphics, audio or gameplay.

after the console check, run `python tools/arm32/launch.py DEVICE_SERIAL` to diagnose startup. this copies the imported game directory into the test package without copying the save directory. it prints the guest exit status and selected log lines. inspect assets/game.log inside the test package for details. the diagnostic display uses the X server from [Winlator 7.1](https://github.com/brunodev85/winlator/releases/tag/v7.1.0). it requires an unlocked phone. the display can show X11 windows, but full game rendering is unverified.
