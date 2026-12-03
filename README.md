<h1><img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher.png" alt="Plain icon" width="40" align="left" /> Plain</h1>

Go back in time and turn your smartphones into bricks. Together we will stop doomscrolling

## Features

- **Plain home screen**: plain and simple home UI, apps not even getting their own icons
- **Home styles** (Settings, Home style): **Minimal**, the original list, or **Stage**, a workstation look with free windows you drag, resize and maximise (shell, screen mirror, processes, web, notes, to-do, recorder, vault, chess, map, stats and cloud panels), a rail of parked windows, a configurable dock, an app library and search over everything. Stage also themes settings, gates and the keyboard, and has five wallpapers (Eclipse, Contour, Graphite, Dusk ridges, Aurora). If it fails to start twice in a row, home falls back to Minimal
- **Flagged-app gating**: countdown before you can use those gross addictive apps
- **Search**: apps, notes, to-dos, files, contacts and settings in one box. Operators (`"phrase"`, `-word`, `pdf:`, `note:`, `in:week`), a Best match group that learns what you pick, a calculator and unit converter, `todo ...` / `note ...` quick capture, and (opt-in) search inside text, Office, EPUB and PDF files (PDFs with a text layer only)

And when you ever want to change the settings, you need to wait and solve some math problems (we all know you ain't doing no math)

## Requirements

- Android 8.0+
- JDK 21
- Python 3.12 (set `CHAQUOPY_PYTHON` if it is not found)

## Building

```
./gradlew assembleDebug
```

The debug APK is produced at `app/build/outputs/apk/debug/app-debug.apk`.