# Contributing

## Before you start

- Read [README.md](README.md) and [ARCHITECTURE.md](ARCHITECTURE.md). Section 3 lists what is
  missing and why.
- For a large change, open an issue first.
- Never add Minecraft game files, Mojang assets, or third-party launcher code.

## Build and test

```bash
./gradlew test           # 32 tests
./gradlew installDist    # runnable distribution in build/install/nexlauncher
```

Windows: `gradlew.bat test`. Details: [docs/BUILD.md](docs/BUILD.md).

## Code rules

- Kotlin/JVM 17. No runtime dependencies: HTTP, JSON, hashing and threading use the JDK. Keep it
  that way unless there is a strong reason.
- Every downloaded file is verified. A checksum mismatch must be reported, never accepted.
- Long work gets a progress line on the console; silent waits are bugs.
- Do not print access tokens. `redactSecrets()` exists for a reason.
- Errors go to the console and to the launch log with an exit code: `0` ok, `1` failure, `2` usage.
- Match the existing style and file layout under `src/main/kotlin/com/nexlauncher/pc`.

## Pull requests

- One topic per pull request.
- Say what you ran, and what you could not run. Windows-only paths should be named as unverified if
  you did not run them on Windows.
- New commands need a line in [docs/FEATURES.md](docs/FEATURES.md) and a test where possible.

## Licence

No licence has been granted yet. By contributing you agree that your work can be distributed under
whatever licence the maintainer chooses later.
