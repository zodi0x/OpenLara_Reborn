# OpenLara Reborn

**A modernized classic Tomb Raider engine build for newer Android phones, maintained by [Zodi0x](https://github.com/zodi0x/OpenLara_Reborn).**

Built on top of the incredible **[OpenLara](https://github.com/XProger/OpenLara)** engine by **Timur "XProger" Gagiev** and its contributors.

[![Release](https://img.shields.io/badge/Release-v1.0.0-orange.svg)](https://github.com/zodi0x/OpenLara_Reborn/releases/tag/1.0.0)
[![License](https://img.shields.io/badge/License-BSD%202--Clause-blue.svg)](LICENSE)
[![Platform](https://img.shields.io/badge/Android-arm64--v8a%20%7C%20armeabi--v7a-green.svg)](#android-modernization)
[![API](https://img.shields.io/badge/Android%20API-21%E2%80%9335-blue.svg)](#android-modernization)
[![Page%20Size](https://img.shields.io/badge/Page%20Size-16%20KB%20aligned-brightgreen.svg)](#android-modernization)

---

## Android Modernization

OpenLara Reborn updates the Android port so it builds cleanly and runs reliably on modern smartphones:

- **64-bit & 32-bit ARM support**: Compiles native libraries for both **`arm64-v8a`** (modern phones) and **`armeabi-v7a`** (older 32-bit devices).
- **16 KB page-size ready**: Built with **NDK r28 (`28.2.13676358`)**, `-Wl,-z,max-page-size=16384`, uncompressed native libs (`useLegacyPackaging = false`), and verified with `zipalign -c -P 16` for Android 15+ devices.
- **Updated toolchain**: Migrated from Gradle 4.1 / AGP 3.0.1 / JCenter to **Gradle 8.8**, **AGP 8.6.1**, **`google()` + `mavenCentral()`**, **CMake 3.22.1**, **`compileSdk 35` / `targetSdk 35`**, and **`minSdk 21`**.
- **Removed discontinued Google VR SDK**: Replaced the abandoned 2017 `com.google.vr:sdk-base:1.80.0` (JCenter-only) dependency with standard Android **`Activity` + `GLSurfaceView` (OpenGL ES 3.0)** and `setPreserveEGLContextOnPause(true)`. Disabled `VR_SUPPORT` on Android and gated the stereo menu VR entry behind `VR_SUPPORT`.
- **Rebranded Android identity**:
  - **App name**: `OpenLara Reborn`
  - **Package / Application ID**: `com.zodi0x.openlara`
  - **Version**: `1.0.0`
  - **Logcat tag**: `OpenLaraReborn`
- **Easy home-directory game files**: Uses **`/storage/emulated/0/OpenLara/`** for both game data and save files so files are easy to paste, inspect, and back up from any file manager.
- **First-time Setup UI** ([`SetupActivity`](src/platform/android/app/src/main/java/com/zodi0x/openlara/SetupActivity.java)):
  1. Requests storage access (`MANAGE_EXTERNAL_STORAGE` on Android 11+, legacy `READ_EXTERNAL_STORAGE` / `WRITE_EXTERNAL_STORAGE` on Android 6–10).
  2. Auto-creates `/storage/emulated/0/OpenLara`, copies the path to clipboard, optionally creates `level/1`, `level/2`, `level/3`, `audio`, and `video` subfolders, and includes a built-in **Import Folder…** picker (SAF recursive copy with live progress).
  3. Automatically scans and verifies supported Tomb Raider entry files (matching `src/gameflow.h`) and enables **Start OpenLara Reborn** once ready.
  4. Skips setup on future launches automatically unless permission is revoked or game files are missing.

---

## Quick Start (Android)

> **No copyrighted game files are included.** You must supply your own legally obtained copy of classic Tomb Raider data files.

1. Download and install [**`OpenLaraReborn-v1.0.0-arm64-v8a-armeabi-v7a.apk`**](https://github.com/zodi0x/OpenLara_Reborn/releases/download/1.0.0/OpenLaraReborn-v1.0.0-arm64-v8a-armeabi-v7a.apk) from the [Releases page](https://github.com/zodi0x/OpenLara_Reborn/releases/tag/1.0.0).
2. Open **OpenLara Reborn**.
3. On the **First-Time Game Files Setup** screen:
   - Tap **Grant Storage Access** and enable file access for **OpenLara Reborn** (Android 11+ opens *All files access*).
   - Copy your game files into **`/storage/emulated/0/OpenLara/`** using your file manager — **or** tap **Import Folder…** to copy a folder from anywhere on your phone directly into `/storage/emulated/0/OpenLara/`.
   - Confirm your game appears under **Detected Game Files**, then tap **Start OpenLara Reborn**.

### Supported Game File Layouts

Place any of the following inside **`/storage/emulated/0/OpenLara/`**:

| Game | Easy-Start Layout | Standard `level/` Layout |
| --- | --- | --- |
| **Tomb Raider I (PC)** | `DATA/GYM.PHD` (or `GYM.PHD`) | `level/1/TITLE.PHD` |
| **Tomb Raider I (PSX)** | `PSXDATA/GYM.PSX` | `level/1/TITLE.PSX` |
| **Tomb Raider I (Saturn)** | `DATA/GYM.SAT` | `level/1/TITLE.SAT` |
| **Tomb Raider II (PC)** | `data/ASSAULT.TR2` (or `assault.TR2`) | `level/2/TITLE.TR2` |
| **Tomb Raider II (PSX)** | `DATA/ASSAULT.PSX` | `level/2/TITLE.PSX` |
| **Tomb Raider III (PC)** | `data/JUNGLE.TR2` (cutscenes in `cuts/`) | `level/3/TITLE.TR2` |
| **Tomb Raider III (PSX)** | `DATA/JUNGLE.PSX` (cutscenes in `CUTS/`) | `level/3/TITLE.PSX` |
| **Tomb Raider IV (PC)** | `data/angkor1.tr4` | — |

Optional media folders:
- `audio/` — soundtrack / ambient audio tracks
- `video/` or `FMV/` — full-motion video cutscenes

> **Tip**: Keep exact folder and file casing as shown above for best compatibility across all Android filesystems.

---

## Building Android from Source

### Prerequisites
- **JDK 17+** (tested with OpenJDK 21)
- **Android SDK** with:
  - `platforms;android-35`
  - `build-tools;35.0.0`
  - `ndk;28.2.13676358`
  - `cmake;3.22.1`
- **Gradle 8.8** (or use Android Studio / `./gradlew`)

### Build Debug APK

```bash
cd src/platform/android
gradle assembleDebug
```

Output APK:

```text
src/platform/android/app/build/outputs/apk/debug/app-debug.apk
```

### Verify 16 KB Page Alignment

```bash
# Check APK zip alignment (16 KB pages)
$ANDROID_HOME/build-tools/35.0.0/zipalign -c -P 16 -v 4 \
  src/platform/android/app/build/outputs/apk/debug/app-debug.apk

# Check ELF LOAD segment alignment (must be 0x4000)
$ANDROID_HOME/ndk/28.2.13676358/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-readelf -l \
  src/platform/android/app/build/intermediates/stripped_native_libs/debug/stripDebugDebugSymbols/out/lib/arm64-v8a/libgame.so | grep LOAD
```

### Notes on Other Platforms
The rest of the multi-platform engine source under `src/platform/` remains intact from upstream OpenLara.

---

## Credits & Attribution

**OpenLara Reborn** is maintained and rebranded for modern Android devices by **Zodi0x** ([zodi0x/OpenLara_Reborn](https://github.com/zodi0x/OpenLara_Reborn)).

Full credit for the original engine goes to:
- **Timur "XProger" Gagiev** — creator and lead author of **[OpenLara](https://github.com/XProger/OpenLara)**
  - Upstream repo: https://github.com/XProger/OpenLara
  - WebGL demo: http://xproger.info/projects/OpenLara/
  - YouTube: https://www.youtube.com/c/TimurGagiev
  - Twitter: https://twitter.com/XProger_san
  - Telegram: https://t.me/openlara
- **All OpenLara contributors** who built and maintained the cross-platform engine, renderers, audio, and format support.
- Bundled third-party libraries under `src/libs/`: `stb_vorbis`, `minimp3`, `tinf`, and others per their respective licenses.

---

## License

This project is licensed under the **BSD 2-Clause License** — see the [LICENSE](LICENSE) file for details.

- Original copyright: `Copyright (c) 2018, Timur "XProger" Gagiev`
- Modifications & Android Reborn port: `Copyright (c) 2026, Zodi0x`

*Tomb Raider is a trademark of its respective copyright holders. This repository contains only open-source engine code and does not include any original game assets.*
