<div align="center">

<img src="branding/nexlauncher-logo.png" width="120" alt="NexLauncher logo">

# NexLauncher for Windows

**The Minecraft: Java Edition launcher engine for Windows — real installs, isolated instances,
performance presets, Modrinth installer.**

[![Java](https://img.shields.io/badge/Java-17%2B-f89820?logo=openjdk&logoColor=white)](#requirements)
[![Kotlin](https://img.shields.io/badge/Kotlin-1.9.24-7f52ff?logo=kotlin&logoColor=white)](#requirements)
[![Version](https://img.shields.io/badge/engine-0.1.0-5bea9b)](CHANGELOG.md)

[Features](#features) · [Install](docs/INSTALL.md) · [Build](docs/BUILD.md) · [Known issues](docs/KNOWN_ISSUES.md) · [Roadmap](docs/ROADMAP.md)

</div>

---

## What this is

NexLauncher for Windows is a **Minecraft: Java Edition launcher engine** written in Kotlin/JVM with
no runtime dependencies. It installs the game from Mojang's servers, keeps each instance separate,
merges the Fabric loader, resolves optimised mods from Modrinth, signs in with a Microsoft account
and starts the game with a real Java command line.

**Read this first:** the engine is complete and tested, but it is a **terminal application today**.
The desktop window, the in-game HUD client and the Windows installer are the next milestones. There is
no `.exe` release yet, and this repository does not pretend otherwise — see
[docs/KNOWN_ISSUES.md](docs/KNOWN_ISSUES.md).

The Android launcher is a separate product with its own repository:
[NexLauncher-Android](https://github.com/NOT-ARAAF/NexLauncher-Android).

## Status

| Part | State |
| --- | --- |
| Engine (install, instances, launch, accounts, installer) | Working, 32 unit tests pass |
| Command line | Working |
| Desktop GUI | Not started |
| Windows `.exe` installer | Not built. No Windows machine was available; the build recipe is in [docs/BUILD.md](docs/BUILD.md) and the workflow builds an app image on a runner, but that has not been run |
| In-game HUD | Separate Fabric mod, not in this repository |

## Features

| Area | What works |
| --- | --- |
| Version metadata | Every Mojang version, snapshots and old releases; modern `arguments` and legacy `minecraftArguments`; rules for OS, arch, version and features |
| Install | Client jar, libraries, native classifiers, asset index, every asset object; SHA-1 verified, byte-range resume, re-runnable as repair |
| Instances | Separate game dir, `mods`, `resourcepacks`, `shaderpacks`, `saves`, `logs`, natives, RAM and JVM arguments; JSON on disk, so they are portable |
| Fabric | Loader list, profile merge into `fabric-loader-<loader>-<mc>`, Maven library resolution, launches the vanilla client jar |
| Quilt | Same profile merge flow |
| Forge / NeoForge | Vendor installer run headlessly, result imported |
| Performance presets | Five presets from Potato to Maximum, written into `options.txt` without touching keys the launcher does not own |
| Modrinth installer | Mods, modpacks, resource packs, shaders and worlds: search, info, versions, install with required dependencies, update, remove |
| Modpacks | Import and export `.mrpack` |
| Worlds | List, import, export, rename and delete world folders in `saves/` |
| Accounts | Microsoft device-code sign-in, tokens stored with `0600`, offline fallback that says so |
| Logs | Per-launch log file and the newest crash report, with the useful lines |
| Wardrobe | Local capes and skins, export as PNG |

Full command reference: [docs/FEATURES.md](docs/FEATURES.md). Design notes and verification runs:
[ARCHITECTURE.md](ARCHITECTURE.md).

## Requirements

- **Windows 10 or 11** (the engine also runs on Linux and macOS).
- **Java 17 or newer**. Temurin/Adoptium is a good choice.
- About 700 MB of disk per modern Minecraft install.
- Internet access for the first install.

## Quick start (Windows)

```bat
git clone https://github.com/NOT-ARAAF/NexLauncher-PC.git
cd NexLauncher-PC
gradlew.bat installDist

build\install\nexlauncher\bin\nexlauncher.bat selftest
build\install\nexlauncher\bin\nexlauncher.bat versions --limit 5
build\install\nexlauncher\bin\nexlauncher.bat install 1.21.4
build\install\nexlauncher\bin\nexlauncher.bat create Survival 1.21.4 --memory 6144
build\install\nexlauncher\bin\nexlauncher.bat launch Survival
```

An optimised Fabric instance:

```bat
build\install\nexlauncher\bin\nexlauncher.bat create Perf 1.21.4 --loader fabric
build\install\nexlauncher\bin\nexlauncher.bat optimize Perf --preset high
build\install\nexlauncher\bin\nexlauncher.bat launch Perf
```

`launch --dry-run` prints the exact Java command with the session token redacted, and starts nothing.
Instances live in `%APPDATA%\NexLauncher` by default; set `NEXLAUNCHER_HOME` to change that.

## Build

```bat
gradlew.bat test
gradlew.bat installDist
gradlew.bat jpackageImage        :: app image with NexLauncher.exe, needs JDK 17+
```

`jpackageImage` is a Gradle task on a Windows machine only. It has **not** been run. Details and the
GitHub Actions workflow: [docs/BUILD.md](docs/BUILD.md).

## Screenshots

There are **no screenshots** in this repository. The engine has no GUI, so a screenshot would have to
show a terminal session. Example sessions are in [docs/INSTALL.md](docs/INSTALL.md). Real screenshots
will be added when the desktop window exists.

## Links

- Changelog: [CHANGELOG.md](CHANGELOG.md)
- Issues: [open an issue](../../issues/new/choose)
- Contribution guide: [CONTRIBUTING.md](CONTRIBUTING.md)
- Architecture and open questions: [ARCHITECTURE.md](ARCHITECTURE.md)
- Website: <https://nexlauncher-apk-download-4pznb2-preview.freebuff.site>

## Legal

Minecraft is a trademark of Mojang Studios. NexLauncher is unofficial and is not affiliated with
Mojang, Microsoft, Modrinth, CurseForge/Overwolf, FabricMC, Quilt, MinecraftForge or NeoForged. Game
files are downloaded from official servers at install time and are never redistributed.

**License: none granted yet.** This source is published for review and contribution, but no
open-source licence has been chosen, so all rights are reserved.
