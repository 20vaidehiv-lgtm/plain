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
- JDK 21 (JDK 17 is not supported; `pdfiumandroid` requires JDK 21)
- Gradle 8.7
- Android SDK Platform 36
- Python 3.12

## Setup

### 1. Install JDK 21

Install JDK 21 and make sure `JAVA_HOME` points to its installation directory and that its `bin` directory is on your `PATH`.

Verify the installation:

```bash
java -version
```

### 2. Install Gradle 8.7

Install Gradle 8.7 and add its `bin` directory to your `PATH`.

This repository does not include a Gradle wrapper, so use the installed Gradle command.

Verify the installation:

```bash
gradle --version
```

### 3. Install the Android SDK

Install the Android SDK command-line tools or use Android Studio's SDK Manager.

Install **Android SDK Platform 36**.

Make sure sdk.dir points to the Android SDK root directory, not the platforms subdirectory.

Create a `local.properties` file in the repository root and set `sdk.dir` to your Android SDK root directory:

```properties
sdk.dir=/path/to/your/Android/Sdk
```

On Windows, use forward slashes in the path, for example:

```properties
sdk.dir=C:/Users/YourName/AppData/Local/Android/Sdk
```

`local.properties` is machine-specific and should not be committed.

### 4. Install Python 3.12

Install Python 3.12 and make sure it is available on your `PATH`.

Verify the installation:

```bash
python --version
```

Chaquopy will try to find Python 3.12 automatically. If it cannot locate the correct installation, set `CHAQUOPY_PYTHON` to the full path of your Python 3.12 executable.

On Windows PowerShell:

```powershell
$env:CHAQUOPY_PYTHON = "C:\Path\To\Python312\python.exe"
& $env:CHAQUOPY_PYTHON --version
```

On macOS/Linux:

```bash
export CHAQUOPY_PYTHON=/path/to/python3.12
"$CHAQUOPY_PYTHON" --version
```

The environment variable only needs to be set when Chaquopy cannot locate Python 3.12 automatically.

## Building

From the repository root, run:

```bash
gradle assembleDebug
```

The build automatically fetches the Stockfish binary if it is not already present.

The debug APK is produced at:

```text
app/build/outputs/apk/debug/app-debug.apk
```
