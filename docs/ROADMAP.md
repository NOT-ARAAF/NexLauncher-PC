# Roadmap

The engine is done enough to launch Minecraft. The next work is the part users see.

## Next

1. **Desktop window.** A small JVM UI (Compose Desktop or JavaFX) over the same engine: version list,
   instance list, Play button, progress, logs. The engine already exposes everything it needs.
2. **Windows build.** Run `jpackageImage` on Windows, verify the `.exe` starts the game, then create
   an `.exe` installer with WiX or Inno Setup.
3. **Workflow proof.** Run `.github/workflows/windows.yml` once and fix what it finds.
4. **Sign-in without an Azure registration.** Investigate a shared public client id that respects
   Microsoft's terms; until then the per-user registration stays documented.

## Then

5. Auto-update: check a release feed, download, verify, replace on exit.
6. Import an existing `.minecraft` folder, so users keep their worlds and settings.
7. Instance duplication and export as `.mrpack`.
8. Log window with search and "copy report".
9. Keyboard shortcuts and command history in the console.

## Later

10. In-game HUD module in this organisation.
11. World backup on update.
12. Localisation of the console output.

## Not planned

- A paid store, cosmetics sales or account generators.
- Bundling Minecraft files or third-party launcher code.
