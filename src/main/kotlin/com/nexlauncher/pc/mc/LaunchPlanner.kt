package com.nexlauncher.pc.mc

import com.nexlauncher.pc.instances.Instance
import com.nexlauncher.pc.instances.InstancePaths
import com.nexlauncher.pc.util.LauncherPaths
import com.nexlauncher.pc.util.LibraryName
import com.nexlauncher.pc.util.Platform
import com.nexlauncher.pc.util.VersionInfo
import com.nexlauncher.pc.util.ensureDir
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.zip.ZipFile
import kotlin.io.path.exists
import kotlin.io.path.fileSize

data class Account(
    val name: String,
    val uuid: String,
    val accessToken: String = "0",
    val userType: String = "msa",
    val xuid: String = ""
) {
    companion object {
        val offline = Account(name = "Player", uuid = "00000000000000000000000000000000", accessToken = "0", userType = "legacy")
    }
}

data class LaunchCommand(
    val command: List<String>,
    val workingDirectory: Path,
    val classpath: List<Path>,
    val nativesDirectory: Path,
    val warnings: List<String>
) {
    /** Full command for logs and the UI, with the session token replaced. */
    fun redacted(): String {
        val masked = mutableListOf<String>()
        var skipNext = false
        for (argument in command) {
            if (skipNext) {
                masked += "<redacted>"
                skipNext = false
                continue
            }
            if (argument == "--accessToken") skipNext = true
            masked += if (argument.contains(' ')) "\"$argument\"" else argument
        }
        return masked.joinToString(" ")
    }
}

/**
 * Builds the real Java command line: natives extraction, classpath, JVM and game
 * arguments with Mojang's placeholders substituted. The same code path is used by
 * `--dry-run` and by an actual launch, so what you print is what runs.
 */
class LaunchPlanner(private val paths: LauncherPaths) {

    fun build(
        meta: VersionMeta,
        instance: Instance,
        instancePaths: InstancePaths,
        javaExecutable: Path,
        account: Account? = null,
        extraJvmArgs: List<String> = emptyList()
    ): LaunchCommand {
        val warnings = mutableListOf<String>()
        instancePaths.createAll()
        extractNatives(meta, instancePaths.natives, warnings)

        val classpath = ArrayList<Path>()
        for (library in meta.libraries) {
            if (!Rules.allows(library.rules)) continue
            val coordinates = LibraryName.parse(library.name) ?: continue
            if (library.artifact == null) continue
            val path = paths.libraries.resolve(coordinates.relativePath)
            if (!path.exists()) {
                warnings += "Missing library ${coordinates.fileName} — run install/repair"
                continue
            }
            classpath.add(path)
        }
        // A merged loader profile (Fabric/Quilt) has no jar of its own: it runs the
        // vanilla client jar of the version it was merged from.
        val jarCandidates = listOfNotNull(
            paths.versionJar(meta.id),
            meta.raw.string("inheritsFrom").takeIf { it.isNotBlank() }?.let { paths.versionJar(it) },
            paths.versionJar(instance.baseVersion)
        )
        val clientJar = jarCandidates.firstOrNull { it.exists() }
        if (clientJar != null) {
            classpath.add(clientJar)
        } else {
            warnings += "Missing ${meta.id}.jar — run install"
        }

        val hasCustomResolution = instance.resolutionWidth > 0 && instance.resolutionHeight > 0
        val features = buildSet {
            if (hasCustomResolution) add("has_custom_resolution")
            if (instance.fullscreen) add("has_custom_resolution")
        }

        val effectiveAccount = account ?: Account.offline
        val classpathString = classpath.joinToString(Platform.pathSeparator)
        val nativesPath = instancePaths.natives.toAbsolutePath().toString()

        val substitutions = mapOf(
            "auth_player_name" to effectiveAccount.name,
            "version_name" to meta.id,
            "game_directory" to instancePaths.gameDir.toAbsolutePath().toString(),
            "assets_root" to paths.assets.toAbsolutePath().toString(),
            "game_assets" to paths.assets.resolve("virtual").resolve(meta.assets).toAbsolutePath().toString(),
            "assets_index_name" to (meta.assetIndex?.id ?: meta.assets),
            "auth_uuid" to effectiveAccount.uuid,
            "auth_access_token" to effectiveAccount.accessToken,
            "auth_session" to "token:${effectiveAccount.accessToken}:${effectiveAccount.uuid}",
            "clientid" to "nex-launcher-pc",
            "auth_xuid" to effectiveAccount.xuid,
            "user_type" to effectiveAccount.userType,
            "version_type" to meta.type,
            "natives_directory" to nativesPath,
            "launcher_name" to VersionInfo.launcherName,
            "launcher_version" to VersionInfo.version,
            "classpath" to classpathString,
            "classpath_separator" to Platform.pathSeparator,
            "library_directory" to paths.libraries.toAbsolutePath().toString(),
            "resolution_width" to instance.resolutionWidth.toString(),
            "resolution_height" to instance.resolutionHeight.toString()
        )

        val metadataJvm = meta.arguments.resolveJvm(features)
        val jvmArguments = if (metadataJvm != null) {
            metadataJvm.map { substitute(it, substitutions) }
        } else {
            listOf(
                "-Djava.library.path=$nativesPath",
                "-cp",
                classpathString
            )
        }

        val memory = instance.memoryMb.coerceIn(512, 65536)
        val minMemory = (memory / 2).coerceAtLeast(512)
        val userJvm = (instance.jvmArgs + " " + extraJvmArgs.joinToString(" "))
            .split(' ')
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("-Xmx") && !it.startsWith("-Xms") }

        val finalJvm = ArrayList<String>()
        finalJvm += "-Xms${minMemory}M"
        finalJvm += "-Xmx${memory}M"
        finalJvm += "-Dminecraft.launcher.brand=${VersionInfo.launcherName}"
        finalJvm += "-Dminecraft.launcher.version=${VersionInfo.version}"
        finalJvm += jvmArguments.filterNot { it.startsWith("-Xms") || it.startsWith("-Xmx") }
        finalJvm += userJvm

        val gameArguments = meta.arguments.resolveGame(features).map { substitute(it, substitutions) }

        val command = ArrayList<String>()
        command += javaExecutable.toAbsolutePath().toString()
        command += finalJvm
        command += meta.mainClass
        command += gameArguments

        return LaunchCommand(command, instancePaths.gameDir, classpath, instancePaths.natives, warnings)
    }

    /** Extracts the OS-specific native jars into the instance's `.natives` folder. */
    fun extractNatives(meta: VersionMeta, nativesDir: Path, warnings: MutableList<String> = mutableListOf()) {
        nativesDir.ensureDir()
        for (library in meta.libraries) {
            if (!Rules.allows(library.rules)) continue
            val classifier = library.nativeClassifier() ?: continue
            if (library.downloads[classifier] == null) continue
            val coordinates = LibraryName.parse(library.name) ?: continue
            val nativeName = coordinates.copy(classifier = classifier, extension = "jar")
            val jar = paths.libraries.resolve(nativeName.relativePath)
            if (!jar.exists()) {
                warnings += "Missing native library ${nativeName.fileName}"
                continue
            }
            extractJar(jar, nativesDir, library.extractExclude, warnings)
        }
    }

    private fun extractJar(jar: Path, targetDir: Path, excludes: List<String>, warnings: MutableList<String>) {
        runCatching {
            ZipFile(jar.toFile()).use { zip ->
                for (entry in zip.entries()) {
                    if (entry.isDirectory) continue
                    val name = entry.name
                    if (name.startsWith("META-INF/")) continue
                    if (excludes.any { excluded -> name.startsWith(excluded) }) continue
                    val relative = name.substringAfterLast('/')
                    if (relative.isEmpty()) continue
                    val destination = targetDir.resolve(relative)
                    if (destination.exists() && entry.size >= 0 && destination.fileSize() == entry.size) continue
                    zip.getInputStream(entry).use { input ->
                        Files.copy(input, destination, StandardCopyOption.REPLACE_EXISTING)
                    }
                }
            }
        }.onFailure { error ->
            warnings += "Could not extract ${jar.fileName}: ${error.message}"
        }
    }

    private fun substitute(argument: String, values: Map<String, String>): String {
        var result = argument
        for ((key, value) in values) {
            result = result.replace("\${$key}", value)
        }
        return result
    }
}
