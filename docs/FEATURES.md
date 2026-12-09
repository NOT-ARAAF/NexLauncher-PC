# Engine reference

Version 0.1.0. All commands print help with `nexlauncher.bat help`. Exit codes: `0` success,
`1` failure, `2` usage error.

## Versions and install

| Command | What it does |
| --- | --- |
| `versions [--all] [--limit N]` | List releases, or every version with `--all` |
| `plan <version>` | File count and download size before installing |
| `install <version> [--loader fabric[:ver]] [--no-assets] [--libraries-only] [--concurrency N]` | Real install with SHA-1 verification and resume |
| `selftest` | Live checks of every service the launcher uses |

## Instances

| Command | What it does |
| --- | --- |
| `instances` | List instances with version, loader, memory and last played |
| `create <name> <version> [--loader fabric\|forge\|neoforge[:ver]] [--memory MB] [--java path]` | Create an isolated instance; installs the loader first |
| `delete <name>` | Delete the instance and its game directory |
| `launch <instance> [--dry-run] [--account UUID]` | Build the command and start the game; `--dry-run` only prints it |

Each instance has its own `mods`, `resourcepacks`, `shaderpacks`, `saves`, `logs` and `.natives`
folder, plus its own RAM and JVM arguments, stored as JSON.

## Loaders

| Command | What it does |
| --- | --- |
| `create ... --loader fabric[:ver]` | Merges the Fabric profile and resolves its libraries |
| `forge <mc> [--version V]` / `forge --list <mc>` | Run the Forge installer headlessly, or list builds |
| `neoforge <mc> [--version V]` / `neoforge --list <mc>` | The same for NeoForge |

## Performance

| Command | What it does |
| --- | --- |
| `presets` | List the five presets, from Potato to Maximum |
| `optimize <instance> --preset <id> [--dry-run]` | Install compatible performance mods from Modrinth and write `options.txt` |

The optimiser knows Sodium, Lithium, FerriteCore, ImmediatelyFast, EntityCulling, ModernFix, C2ME,
Krypton, BadOptimizations and MemoryLeakFix. Projects without a build for your version and loader are
skipped, not forced.

## Installer (Modrinth)

| Command | What it does |
| --- | --- |
| `installer search <kind> <query> [--mc V] [--loader L]` | Browse mods, modpacks, resource packs or shaders |
| `installer info <kind> <slug>` / `installer versions <kind> <slug>` | Project details and files for this game version |
| `installer install <instance> <kind> <slug> [--version V] [--no-deps]` | Download, verify and install; required dependencies included |
| `installer installed <instance>` / `installer update <instance> [slug]` / `installer remove <instance> <slug>` | Manage installed content |
| `installer worlds <instance>` / `world-import` / `world-download` / `world-export` / `world-rename` / `world-delete` | Manage worlds in `saves/` |

Modpacks: `pack import <file> [--name N]`, `pack export <instance> --out file.mrpack`,
`pack info <file>`.

## Accounts, settings, logs

| Command | What it does |
| --- | --- |
| `auth login --client-id <id>` / `auth status` / `auth logout` | Microsoft device-code sign-in |
| `settings [key] [value]` | Memory, Java path, concurrency, language, theme, updates |
| `java` | List detected Java runtimes |
| `version` | Engine version and platform |

Each launch writes `logs/<instance>-<timestamp>.log` and prints the useful lines of the newest crash
report.

## Wardrobe

| Command | What it does |
| --- | --- |
| `marketplace [--kind capes\|skins] [query]` | Browse the free, locally generated cosmetics |
| `cosmetics install <id>` / `equip <id> [--visibility V]` / `unequip <slot>` / `export <id> --out x.png` | Local wardrobe |

The wardrobe is free and local. There is no store and no payment path.

## Design rules

- Every download is verified. A mismatch is reported, never accepted.
- Tokens never appear on the console; `--dry-run` redacts them.
- No hidden waits: downloads print progress and can be resumed.
- Nothing is installed outside the launcher home folder and the instance directories.
