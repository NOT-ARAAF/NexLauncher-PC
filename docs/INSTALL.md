# Install and use on Windows

The fastest way is the release zip: install Java 17, unzip, run `NexLauncher.exe`. The steps below
build from source instead.

## 0. From the release zip

1. Download `NexLauncher-0.2.0-windows-x64.zip`.
2. Unzip it; the `app` folder must stay next to `NexLauncher.exe`.
3. Install Java 17 if `java -version` fails: <https://adoptium.net>.
4. Run `NexLauncher.exe`; use **Versions** to install a game.

## 1. Install Java 17

Download Temurin 17 from <https://adoptium.net> and install it. Check it:

```bat
java -version
```

You should see `17` or newer.

## 2. Get the engine

**Option A — with Git:**

```bat
git clone https://github.com/NOT-ARAAF/NexLauncher-PC.git
cd NexLauncher-PC
gradlew.bat installDist
```

**Option B — with a ZIP:** download the repository ZIP, extract it, open a terminal in the folder and
run `gradlew.bat installDist`.

The program is now at `build\install\nexlauncher\bin\nexlauncher.bat`. Use the full path, or add
`build\install\nexlauncher\bin` to `PATH`.

## 3. Check the services

```bat
nexlauncher.bat selftest
```

This checks the Mojang manifest, metadata and CDN, Fabric, Modrinth, the performance presets, the
settings file and your Java runtimes. Every line prints OK or the error.

## 4. Install a version

```bat
nexlauncher.bat versions --limit 5
nexlauncher.bat plan 1.21.4
nexlauncher.bat install 1.21.4
```

`plan` shows the file count and download size before anything is fetched. `install` verifies every
file with SHA-1. If it stops, run it again: finished files are skipped.

## 5. Create an instance and play

```bat
nexlauncher.bat create Survival 1.21.4 --memory 6144
nexlauncher.bat launch Survival
```

For an online session, sign in first:

```bat
nexlauncher.bat auth login --client-id <your-azure-application-id>
nexlauncher.bat auth status
```

A Microsoft client id is needed because the Azure application belongs to whoever registers it. Steps:
[README](../README.md#microsoft-sign-in). Without it, `launch` uses an offline profile and says so.

## 6. Add performance mods (optional)

```bat
nexlauncher.bat create Perf 1.21.4 --loader fabric
nexlauncher.bat optimize Perf --preset high
nexlauncher.bat launch Perf
```

The optimiser resolves each mod for your exact version and loader on Modrinth and skips anything
without a compatible build. It also writes the matching `options.txt` values.

## Where files go

| What | Where |
| --- | --- |
| Versions, libraries, assets, instances | `%APPDATA%\NexLauncher` (or `NEXLAUNCHER_HOME`) |
| Logs | `<home>\instances\<name>\logs` |
| Accounts | `<home>\accounts.json`, permissions `0600` |
| Settings | `<home>\settings.json` |

## Remove

Delete the folder you cloned and, if you want the game data gone, `%APPDATA%\NexLauncher`. Nothing is
installed in the registry.

## Troubleshooting

| Symptom | Fix |
| --- | --- |
| `'java' is not recognized` | Install Java 17 and open a new terminal |
| `gradlew.bat` fails on a proxy | Set `GRADLE_OPTS="-Dhttps.proxyHost=... -Dhttps.proxyPort=..."` |
| Install stops at a hash mismatch | Run the same `install` again; the bad file is fetched again |
| `launch` says offline profile | Run `auth login --client-id ...` first |
| Game crashes at start | Read the printed crash report lines; the full file is in the instance `crash-reports` |
| `jpackageImage` fails | It needs Windows and JDK 17+; it is not required to run the engine |
