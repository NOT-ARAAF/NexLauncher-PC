# Changelog

Version numbers follow the engine version. Dates are release dates.

## 0.3.0 — 10 December 2026

**The window looks like a modern client launcher.**

- The window is now drawn by the launcher itself: a custom title bar with minimise, maximise and
  close, a resizable frame drawn by hand, and a 68 px icon rail with code-drawn glyphs.
- New Home dashboard: a hero banner with the selected instance, four status cards (version, mods,
  memory, files verified), a version tile grid and the live console.
- New Play screen: instance cards with the per-instance settings beside them (memory, Java, preset).
- New Downloads screen: a live task list that refreshes while files download.
- The mod and content browser puts the search row at the top of the panel.
- Deeper palette, softer cards and a consistent component set (`Chrome.kt`, `UiKit.kt`).
- Sections that were placeholders are gone: Instances and Installer merged into Play and the content
  browser.
- 36 tests still pass.
- Windows package rebuilt by the same CI job: `NexLauncher-0.3.0-windows-x64.zip`.

### Separate download: in-game HUD

- HUD mod 1.2.0 for Fabric 1.20.1: FPS, CPS, keystrokes, coordinates, armour, potions, ping, memory,
  server info, waypoints, a clock and a toggle-all key, with three layouts and a drag editor.

## 0.2.0 — 9 December 2026

**The engine now has a window.**

- New desktop window (Swing, no extra libraries, one jar): Home, Versions, Instances, Installer,
  Accounts, Logs and Settings, with a fixed sidebar and a status bar.
- Home: instance picker, big Play button, live console, memory / Java / file status.
- Versions: search and filter Mojang's manifest, download with file progress, create an instance
  from the download in one step, optional Fabric merge.
- Instances: memory stepper, Java choice, performance preset, optimise, repair, open folder,
  delete, new-instance dialog.
- Installer: Modrinth search and install (mods, modpacks, resource packs, shaders) into the
  selected instance, with required dependencies.
- Accounts: Microsoft device-code sign-in inside the window, account list, remove.
- Logs: newest launch log plus the current session output.
- Settings: default memory, parallel downloads, Java runtime, notifications, folder size and
  shortcuts.
- No arguments opens the window; any command keeps the old CLI behaviour.
- `jpackageImage` task for a Windows app image (Windows only, untested).
- 4 new tests for the window state: **36 tests** in total.
- Windows package: Launch4j executable plus the engine jars, zipped as
  `NexLauncher-0.2.0-windows-x64.zip` (2,282,006 bytes,
  SHA-256 `79ab4f73cff025566abf07b406447dd03376f12a58101d7fc7bc227cbbaa42fd`), built by the GitHub
  Actions Windows job.

### Verified in this release

- `gradlew test`: 36 tests pass.
- `selftest` against the live services: Mojang manifest (931 versions), metadata (115 libraries),
  download plan (68 files, 121 MB), CDN, Fabric (255 loaders), Modrinth, performance catalogue.
  8 of 9 checks pass; the Java check fails only because the build machine has no `java` on `PATH`.
- Every screen rendered headlessly to PNG; the images are in `docs/screenshots`.

### Not verified

- The window has not been opened on Windows. The build machine has no Windows desktop and no
  display.
- The `.exe` was produced and checked as a 32-bit/64-bit PE file with the right runtime and jar
  paths, but it was not started.

## 0.1.0 — engine milestone

- Mojang install pipeline: client jar, libraries, native classifiers, asset index and all assets,
  SHA-1 verified, byte-range resume, repair.
- Isolated instances with their own game directory, memory, Java runtime and JVM arguments.
- Fabric profile merge and library resolution; Quilt through the same flow; Forge and NeoForge
  through their headless installers.
- Microsoft device-code sign-in, token storage with `0600`, automatic refresh, offline fallback.
- Modrinth installer: search, project info, versions, install with required dependencies, update,
  remove, for mods, modpacks, resource packs, shaders and worlds.
- Modpack import and export (`.mrpack`), world import, export, rename and delete.
- Five performance presets and a mod optimiser that skips projects without a compatible build.
- Crash report and per-launch log capture.
- Local wardrobe: capes and skins, PNG export.
- 32 unit tests.
