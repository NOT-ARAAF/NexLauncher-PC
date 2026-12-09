# Build on Windows

## Toolchain

| Tool | Version |
| --- | --- |
| JDK | 17 or newer (Temurin recommended) |
| Gradle | 8.7 (wrapper included) |
| Kotlin | 1.9.24 |
| jpackage | Comes with JDK 17+, used for the app image |

No Android SDK, no Node, no extra libraries. The engine has no runtime dependencies.

## Steps

```bat
git clone https://github.com/NOT-ARAAF/NexLauncher-PC.git
cd NexLauncher-PC

:: 1. tests
gradlew.bat test

:: 2. runnable distribution
gradlew.bat installDist
:: build\install\nexlauncher\bin\nexlauncher.bat

:: 3. single jar
gradlew.bat jar
:: build\libs\nexlauncher-0.1.0.jar
java -jar build\libs\nexlauncher-0.1.0.jar version

:: 4. app image with NexLauncher.exe (Windows only, JDK 17+)
gradlew.bat jpackageImage
:: build\jpackage\NexLauncher\NexLauncher.exe
```

## Windows zip (what the release uses)

`NexLauncher.exe` is a Launch4j wrapper around `app/nexlauncher-0.2.0.jar`. The release zip contains
the exe, the three engine jars and a `README.txt`. Java 17 or newer is required on the PC.

```bash
gradlew.bat installDist
# get Launch4j 3.50 linux-x64.tgz from SourceForge, then:
java -jar launch4j.jar launch4j.xml
```

Config used for 0.2.0: `dontWrapJar=true`, `headerType=gui`, `jar=app/nexlauncher-0.2.0.jar`,
`mainClass=com.nexlauncher.pc.MainKt`, classpath `app/*.jar`, `minVersion=17`.

## About the EXE

`jpackageImage` uses `jpackage --type app-image`. The result is a folder with `NexLauncher.exe`, a
private Java runtime and the application jar. It is a real Windows executable, but:

- it is **not an installer**; an `.exe` installer needs WiX Toolset 3 (or an MSI build), and
- **it has not been built here.** No Windows machine was available in the author's environment. The
  task exists, the workflow tries it, and both are marked unverified until someone runs them.

An `.exe` installer can be added later with `jpackage --type exe` plus WiX, or with Inno Setup.

## Automatic builds

`.github/workflows/windows.yml` runs on `windows-latest`:

1. sets up JDK 17,
2. runs `gradlew.bat test`,
3. builds `installDist` and zips it,
4. runs `jpackageImage` and zips the app image,
5. uploads both as artifacts, and attaches them to a GitHub release when you push a tag `v*`.

The workflow has **not run yet**. The first push is the test. It needs no secrets.

## Linux and macOS

The engine is cross-platform:

```bash
./gradlew test
./gradlew installDist
./gradlew jpackageImage     # produces .app on macOS, app-image folder on Linux
```

The launcher then needs Java 17+ and a Minecraft account, the same as on Windows.
