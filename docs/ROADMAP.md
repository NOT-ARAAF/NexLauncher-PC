# Roadmap

The engine is done enough to launch Minecraft. The next work is the part users see.

## Next

1. **Windows test pass.** Run the 0.2.0 window on real Windows 10 and 11, capture real screenshots,
   fix what the test finds.
2. **Code signing and an installer.** A certificate removes the SmartScreen warning; WiX or Inno Setup
   adds a Start-menu entry and an uninstaller.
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
