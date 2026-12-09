# Changelog

The engine starts at 0.1.0. There is no packaged Windows build yet.

## 0.1.0 — engine milestone

First published engine source.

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

### Not in this version

- Desktop GUI, Windows installer, auto-update.
- In-game HUD (ships as a separate Fabric mod outside this repository).
- A signed `.exe` release. The build recipe exists; no Windows machine was available to produce and
  verify one.
