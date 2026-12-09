# NexLauncher PC — architecture and status

This document records what was studied before writing code, what exists today, how it is
built, which licences constrain it, and what is deliberately not implemented yet.

It is intentionally blunt: a launcher that claims features it does not have is worse than a
smaller launcher that does.

---

## 1. What was studied

### Lunar Client (proprietary)

Public material: `lunarclient.com`, the `/features` and support pages, the changelog, and the
public GitHub organisation.

Findings that shaped this design:

- **Launcher shell**: a single window with a left navigation rail (News, Profiles/Versions, Cosmetics,
  Store, Settings), a large central Play area showing the selected profile with its version and
  installed mods, and a right-hand column of news/announcements. Download and update progress is
  surfaced inline on the Play button, not in a separate screen.
- **Profiles as first-class objects**: a profile = Minecraft version + client module set + settings.
  Switching profiles switches the whole mod set. Profiles have custom icons, tags and per-profile
  settings, and can be duplicated.
- **Client modules**: ~75 in-game modules (FPS, CPS, Keystrokes, Coordinates, Armor Status, Potion
  Effects, Zoom, Freelook, Toggle Sprint, Waypoints, Crosshair, and more) with a mod menu, a global
  HUD editor, per-module positions/scales/colours, and separate client keybinds.
- **Performance**: Sodium/OptiFine modules plus their own "Turbo Entities"/chunk-loading work,
  surfaced as toggles (chunk update threads, deferred chunk updates, entity culling, block-face
  culling) and per-setting impact labels.
- **Cosmetics**: wardrobe with equip/preview, marketplace, creator cosmetics, per-type visibility
  (everyone / friends / self / nobody).
- **Accounts**: Microsoft only, multi-account switching, per-profile account binding.

Lunar's launcher and client source is **not public**; nothing was copied. Only behaviour visible in
public documentation/screenshots was used as a design reference, and the visual language here is
our own (see §7).

### OneClient / OneLauncher / PolyPlus (Polyfrost, GPL-3.0)

Public: the `Polyfrost/OneLauncher` monorepo (Rust + Tauri shell, `cargo-packager` installers),
`Polyfrost/PolyPlus` (the in-game companion mod, Stonecutter multi-version Gradle build),
`Polyfrost/OneClient` Kotlin sources, plus the project pages and Modrinth listings.

Findings:

- **One-click mod sets**: the client ships a curated bundle of open-source mods per Minecraft
  version, updated automatically; users can add/remove their own on top. Compatibility is decided
  per version/loader, not assumed.
- **One mod menu for everything**: a single config UI (OneConfig) covers HUD and settings regardless
  of which mod a feature comes from; the HUD editor is shared.
- **Native, not web-tech**: they explicitly market a native launcher as a performance/reliability
  feature. `cargo-packager` produces NSIS/DMG/AppImage/deb with auto-update built in.
- **Instance model**: launcher manages instances with separate game dirs, per-instance mod loader
  choice (Fabric/Quilt/Forge/NeoForge), tags, icons, user binding, folders, desktop shortcuts.
- **World hosting (PolyPlus)**: a mod-side "Host a world" action replaces Open-to-LAN; invites go to
  friends/parties through Polyfrost's backend; joiners need PolyPlus too. Host chooses game mode and
  cheats. It requires accepting Polyfrost's Terms/Privacy — i.e. hosting is a **service**, not a
  peer-to-peer trick: a relay and an account system sit in the middle.
- **Cosmetics**: capes, wings, head/face items, gloves, auras, back/shoulder items, pets, emotes;
  wardrobe preview; marketplace; per-type visibility; nametag badges.
- **Version range**: 1.8.9 (Ornithe) and 1.21.x → current on Fabric, with Stonecutter preprocessor
  comments selecting per-version code paths.

**Licence consequence (important):** OneLauncher and PolyPlus are **GPL-3.0**. This repository does
not copy, port, or link their code. NexLauncher PC is written from scratch against public APIs
(Mojang, Fabric, Modrinth, Microsoft) so the existing Android app (which is not GPL) can keep sharing
a codebase philosophy without becoming a derivative work. If we ever *do* want their code, the whole
client would have to be GPL-3.0 with source — a decision for the project owner, not something to do
silently.

Third-party **mods** are downloaded from Modrinth at the user's request and are never bundled:
Sodium/Lithium/C2ME/Krypton are LGPL-3.0, FerriteCore is MIT, others carry their own terms. A launcher
downloading them from their official distribution channel keeps those licences intact.

### Minecraft launcher protocol (Mojang, public)

`version_manifest_v2.json` → per-version JSON → client jar, libraries (+ native classifiers),
asset index → asset objects, plus the launch argument rules (`os`, `arch`, `features`) and the
placeholder set (`${auth_player_name}`, `${classpath}`, `${natives_directory}`, …). All of that is
implemented here directly, so the PC build does not depend on a third-party launcher library.

---

## 2. What is implemented today (this repository, verified)

`pc/` is a **dependency-free Kotlin/JVM application** (JDK 17+; HTTP, JSON, hashing and threading all
from the standard library). It is the engine the Windows GUI will sit on, and it is usable right now
from a terminal.

| Area | Status | Evidence |
| --- | --- | --- |
| Mojang manifest + metadata | Working | `selftest` reads the live manifest (930 versions) and resolves the latest release |
| Version install (client jar, libraries, natives, assets) | Working | Installed 1.8.9 (32 files) and 1.21.4 libraries/assets; every file SHA-1 verified |
| Native classifier extraction | Working | 1.8.9 LWJGL/jinput/OpenAL `.so`/`.dll` extracted into the instance |
| Repair / idempotent reinstall | Working | Re-run of a completed install: “0 downloaded, 32 already valid” |
| Launch command builder | Working | Real `java` command with classpath, natives path, JVM/game args, rule evaluation, placeholder substitution, token redaction |
| Java discovery | Working | Finds JAVA_HOME, PATH, managed runtimes, Windows vendor folders; executes `-version` to verify |
| Instances | Working | Per-instance game dir, mods, resource packs, shaders, saves, logs, natives, RAM/JVM args; saved as JSON |
| Fabric loader | Working | Loader list, profile merge (`fabric-loader-0.20.1-1.21.4`), Maven base-URL resolution, library download |
| Modrinth | Working | Search + version resolution with loader/Minecraft filters |
| Performance optimiser | Working | Resolved and installed 9 mods for Fabric 1.21.4, skipped MemoryLeakFix with a reason |
| Performance presets | Working | Five presets; `options.txt` merged, unknown keys preserved |
| Microsoft auth | Implemented, not yet exercised end-to-end | Full device-code → XBL → XSTS → Minecraft → profile chain; needs a registered Azure client id and a real account |
| Crash/log capture | Implemented | Per-launch log file, crash-report discovery, marker scanning |
| Tests | 22/22 pass | JSON, rules, coordinates, legacy natives, placeholder/args, merged profile, instances, presets, optimiser, sizes |

Commands: `java`, `versions`, `plan`, `install`, `presets`, `optimize`, `instances`, `create`,
`delete`, `launch`, `mods`, `settings`, `auth`, `selftest`.

### Bugs found and fixed during verification (this is why the checks matter)

1. `meta()` created a *directory* named `<version>.json` instead of the version folder.
2. Modrinth facets sent as separate arrays → HTTP 400.
3. Pre-1.19 native jars live in `downloads.classifiers`, which the parser skipped → no natives.
4. Fabric profile `url` is a Maven **base** URL, not a file URL → SHA-1 mismatch.
5. `--libraries-only` excluded libraries and included assets (inverted).
6. Optimiser fed the merged loader id to Modrinth instead of the Minecraft version.
7. Merged loader profiles have no jar of their own → launch must fall back to the vanilla jar.

Each now has a regression test or a live check (`selftest`, the 1.8.9/1.21.4 runs).

---

## 3. Not implemented yet (and why)

These are the rest of the product brief. None of them are stubbed with fake buttons; they are simply
absent.

| Requested | State | Blocker / plan |
| --- | --- | --- |
| Desktop GUI (sidebar, home, profiles, animations) | **Not started** | Needs a display to build and see. Plan: Compose Desktop over this engine (`pc/src/main/kotlin/.../ui`), reusing every service and instance file; the engine already exposes everything the UI needs. |
| Windows installer, auto-update, shortcuts, uninstall | **Not started** | `jpackage` only produces Windows installers **on Windows**. Plan: GitHub Actions `windows-latest` job → `jpackage --type msi` + Sigstore/SignPath signing + a Sparkle-style update feed. Cannot be produced or tested from this Linux runner. |
| HUD client mod (FPS, CPS, keystrokes, coords, armour, potions, zoom, freelook, waypoints, crosshair, HUD editor, keybinds) | **Not started** | This is a Minecraft mod, not launcher code: needs Fabric Loom, Mojang mappings, and a game instance to test in. Plan: a standalone Fabric mod (`nex-client`) targeting 1.21.x first, HUD elements drawn with our own renderer, config in JSON, HUD editor as an in-game screen. Freelook/zoom need camera mixins; waypoints need world persistence. |
| Free world hosting (“host my world, friends join”) | **Not started** | Unlike cosmetics, this cannot be faked locally: joining across the internet needs a relay/rendezvous service plus a mod on both sides. PolyPlus proves the shape: authenticated host → relay tunnel → invitee, with game-mode/cheats chosen at host time. Building it means running infrastructure (VPS + TLS + tokens + abuse limits), which is an operational decision, not just code. |
| Cosmetics (capes, wardrobe, marketplace) | **Not started** | Capes are only visible to other players if the *other client* renders them, so this depends on the client mod + a small cosmetics API. Marketplace implies payments, refunds, tax and a store policy — deliberately out of scope until the client exists. |
| Modpack import/export | **Not started** | Straightforward once the GUI exists (`.mrpack` is a zip with `modrinth.index.json`); the Modrinth client and instance model already have what it needs. |
| Forge/NeoForge installers | **Not started on PC** | On PC a real JVM can run their installer directly (no JNI bridge needed), but it must be tested per version. Fabric is done first because it is the loader our own client mod would target. |
| Language / theme switching | Settings persisted, not surfaced | Settings keys exist (`language`, `theme`); translation catalogues and theming land with the GUI. |

The Android app is untouched by this work; `pc/` has its own Gradle build and shares no code with
`app/`, so nothing can regress there.

---

## 4. Module map

```
pc/src/main/kotlin/com/nexlauncher/pc/
├── Main.kt, Cli.kt            command surface (also the engine's integration test harness)
├── util/Json.kt               ~250-line strict JSON reader/writer (no runtime dependency)
├── util/Http.kt               java.net.http client: JSON, form posts, resumable downloads, HEAD
├── util/Platform.kt           OS/arch detection, SHA-1/SHA-256, Maven coordinates, size format
├── util/LauncherPaths.kt      home/versions/libraries/assets/instances/runtimes layout
├── mc/MinecraftMeta.kt        manifest, version metadata, library/argument models, rule engine
├── mc/Installer.kt            plan / install / verify / legacy asset layout
├── mc/LaunchPlanner.kt        natives extraction, classpath, real command line, redaction
├── mc/JavaFinder.kt           runtime discovery and probing
├── mc/GameLauncher.kt         process launch, log streaming, crash detection
├── instances/Instance.kt      instance model + store (per-instance game dirs)
├── loaders/Fabric.kt          Fabric profile merge and library install
├── mods/Modrinth.kt           search, versions, downloads (ModSource interface for testing)
├── perf/Performance.kt        presets, catalogue, optimiser, options.txt merge
├── accounts/MicrosoftAuth.kt  device-code MSA → XBL → XSTS → Minecraft, local token store (0600)
└── settings/Settings.kt       launcher preferences (not game options)
```

Design rules kept throughout: **no hard-coded feature claims** (compatibility is resolved from
Modrinth at install time), **no fake state** (missing layers are reported by name), **everything
reversible** (instances are folders; `options.txt` merges instead of overwriting), **tokens never
leave the machine**, and **no runtime dependencies** so the Windows build stays small and starts fast.

---

## 5. Hosting design (when it is built)

For the record, the shape PolyPlus demonstrates and what we would implement:

1. **Client mod** on the host adds “Host world” to the pause menu and replaces Open-to-LAN.
2. On host, the mod opens the integrated server on `127.0.0.1:<port>` and requests a session from our
   API with the player's Minecraft access token.
3. The API returns a short-lived `hostToken` and a relay hostname/port. The mod opens one outbound
   connection to the relay (QUIC/TLS) — no inbound ports, no UPnP, no port forwarding.
4. Invitations are created by the host (friend list, party, or a share code) and delivered over the
   API; each invitee gets a `joinToken` bound to *their* Microsoft identity.
5. The relay matches tokens, enforces the limits (e.g. 3 guests, 8h session, bandwidth cap), and
   bridges bytes. Minecraft's own encryption/session verification still applies end to end.
6. Game mode and cheats are chosen by the host before the invite is issued; the relay never sees
   game data.

What that requires beyond this repository: a hosted relay (small VPS or Cloudflare Spectrum/DO),
a domain, TLS, a token service, logging/abuse policy, and Minecraft-account verification to prevent
token sharing. That is an operations project with real ongoing cost; it is not something a static
site or a local app can provide for free. Advertising “free unlimited hosting” before that exists
would be exactly the kind of claim this project avoids.

---

## 6. Performance philosophy

- Presets change settings that measurably matter (render/simulation distance, entity distance,
  shadows, mipmaps, VSync, heap, GC flags) and never claim FPS numbers.
- The optimiser only installs a mod when Modrinth publishes a build for that exact loader + version;
  otherwise it says why it skipped (see the `MemoryLeakFix` line in the 1.21.4 run).
- Measurement plan for the GUI milestone: log frame-time percentiles (1% low, median) and world-load
  time from the game log, compare vanilla vs optimised on the same seed/settings, publish the raw
  CSV in the repo. No claim without a measurement.

---

## 7. Branding

Nothing from Lunar Client or OneClient is reproduced: no assets, icons, copy, layouts or code.
Our identity is the Android app's: ink canvas, mint-to-cyan accent, “N” mark, `Nex` prefix, and the
same typography direction, so the PC and Android products read as one family.
