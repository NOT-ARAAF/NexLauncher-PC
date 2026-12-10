# NexLauncher for Windows

**A Minecraft: Java Edition launcher for Windows: real installs, isolated instances, Microsoft
sign-in, Modrinth content, performance presets and a desktop window.**

Version **0.2.0**. The engine and the window are one program.

<p align="center"><img src="docs/screenshots/home.png" alt="NexLauncher home screen"></p>

## Download

| File | What it is |
| --- | --- |
| `NexLauncher-0.2.0-windows-x64.zip` | Windows x64 build. Unzip it, install Java 17 (Temurin) if you have none, and run `NexLauncher.exe` |

**[Download from the v0.2.0 release](https://github.com/NOT-ARAAF/NexLauncher-PC/releases/tag/v0.2.0)** ·
2.2 MB (2,282,006 bytes) ·
SHA-256 `79ab4f73cff025566abf07b406447dd03376f12a58101d7fc7bc227cbbaa42fd`

Java 17 or newer is required. The `.exe` is not code-signed, so Windows SmartScreen asks for
*More info → Run anyway* on the first start.

The `Windows build` workflow runs the 36 tests on `windows-latest`, builds `NexLauncher.exe` with
Launch4j and zips the result, so the file in the release comes from a Windows machine.

## What the window does

| Screen | What works |
| --- | --- |
| **Home** | Pick an instance, play, follow the live console, see memory, Java and file status |
| **Versions** | Browse Mojang's manifest, filter releases or snapshots, download with SHA-1 verification and progress, create an instance from the result |
| **Instances** | Per-instance memory, Java runtime, performance preset, repair, optimise, open folder, delete, new instance |
| **Installer** | Search Modrinth for mods, modpacks, resource packs and shaders, install into the selected instance with required dependencies and a live progress line |
| **Accounts** | Microsoft device-code sign-in, stored accounts, remove an account |
| **Logs** | Newest launch log plus this session's output |
| **Settings** | Default memory, parallel downloads, Java, update and notification switches, folder sizes |

The command line still exists and runs the same engine: `NexLauncher.exe` opens the window,
`java -jar app/nexlauncher-0.2.0.jar <command>` runs a command. Every command is listed in
[docs/FEATURES.md](docs/FEATURES.md).

## Screenshots

Rendered from the real panels by `com.nexlauncher.pc.ui.Preview`, so they cannot drift away from the
code. They show an empty install on purpose.

| | |
| --- | --- |
| ![Home](docs/screenshots/home.png) | ![Versions](docs/screenshots/versions.png) |
| ![Instances](docs/screenshots/instances.png) | ![Installer](docs/screenshots/installer.png) |

## Requirements

- Windows 10 or 11, x64.
- Java 17 or newer (Temurin/Adoptium recommended).
- About 1 GB of disk for the launcher plus a modern Minecraft install.
- Internet access for the first install.

## Install

1. Download `NexLauncher-0.2.0-windows-x64.zip`.
2. Install Java 17 if you have none, then unzip it anywhere you can write, for example `C:\Games\NexLauncher`.
3. Run `NexLauncher.exe`.

Windows SmartScreen may warn because the file is not code-signed. Choose **More info → Run anyway**,
or build the exe yourself with the steps in [docs/BUILD.md](docs/BUILD.md). Full steps and
troubleshooting: [docs/INSTALL.md](docs/INSTALL.md).

## First run

1. **Accounts** — paste your Azure client id and sign in, or keep playing offline for single player.
2. **Versions** — pick a release, choose Vanilla or Fabric, press *Download and create instance*.
3. **Home** — press **Play**.

Files go to `%APPDATA%\NexLauncher` by default. Set `NEXLAUNCHER_HOME` to change that.

## Honest status

- The engine is tested: **36 unit tests**, plus a live `selftest` against Mojang, Fabric and
  Modrinth (8 of 9 checks pass in the build environment; Java detection failed only because that
  Linux machine has no `java` on `PATH`).
- The window compiles, renders and its screens were captured headlessly. **It has not been run on a
  Windows desktop** by the author: no Windows machine or display was available. Layout at other
  font settings, and any Windows-only behaviour, is unverified.
- The zip contains a real PE executable built with Launch4j plus the engine jars. The author could
  not start that `.exe` here.
- There is no installer wizard (no Start-menu entry, no uninstall entry). Unzip and run.
- Microsoft sign-in needs your own Azure application id; an id belongs to whoever registers it.

## Build

```bat
gradlew.bat test            :: 36 tests
gradlew.bat installDist     :: runnable distribution
gradlew.bat jpackageImage   :: app image (Windows only, untested)
```

Release zip (exe + jars + runtime): [docs/BUILD.md](docs/BUILD.md) § *Windows zip*.

## Links

- Changelog: [CHANGELOG.md](CHANGELOG.md)
- Architecture: [ARCHITECTURE.md](ARCHITECTURE.md)
- Known issues: [docs/KNOWN_ISSUES.md](docs/KNOWN_ISSUES.md)
- Roadmap: [docs/ROADMAP.md](docs/ROADMAP.md)
- Contribution guide: [CONTRIBUTING.md](CONTRIBUTING.md)
- Website: <https://nexlauncher-apk-download-4pznb2-preview.freebuff.site>

## Legal

Minecraft is a trademark of Mojang Studios. NexLauncher is unofficial and is not affiliated with
Mojang, Microsoft, Modrinth, FabricMC or Quilt. Game files are downloaded from Mojang's servers at
install time and are never redistributed. The bundled Java runtime is Eclipse Temurin 17
(GPLv2 with the Classpath Exception), included unmodified.

**License: none granted yet.** The source is published for review; all rights reserved.
