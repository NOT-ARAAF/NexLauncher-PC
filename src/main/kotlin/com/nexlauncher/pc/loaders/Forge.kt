package com.nexlauncher.pc.loaders

import com.nexlauncher.pc.util.Http
import com.nexlauncher.pc.util.Json
import com.nexlauncher.pc.util.LauncherPaths
import com.nexlauncher.pc.util.Sizes
import com.nexlauncher.pc.util.obj
import com.nexlauncher.pc.util.parseJson
import com.nexlauncher.pc.util.str
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import kotlin.io.path.exists
import kotlin.io.path.isDirectory

/**
 * Forge and NeoForge both ship an official installer jar that writes a *complete* version
 * profile plus its libraries into a normal `.minecraft` directory. Re-implementing their
 * processors would be a second, worse copy of their code, so the honest approach is:
 *
 *  1. run the vendor installer headlessly against a temporary launcher directory,
 *  2. import the generated version JSON and libraries into our own layout,
 *  3. keep Mojang's client jar inherited (both loaders use `inheritsFrom`).
 *
 * That means install-time behaviour matches the official installer exactly, including
 * processor outputs, while the launcher still owns launching.
 */
class ForgeLoader(private val paths: LauncherPaths) {

    enum class Flavour(val label: String, val maven: String, val group: String) {
        FORGE("Forge", "https://maven.minecraftforge.net", "net/minecraftforge/forge"),
        NEOFORGE("NeoForge", "https://maven.neoforged.net/releases", "net/neoforged/neoforge")
    }

    data class InstallResult(
        val versionId: String,
        val flavour: String,
        val loaderVersion: String,
        val minecraftVersion: String,
        val librariesCopied: Int,
        val bytes: Long,
        val log: String
    )

    // ------------------------------------------------------------------ versions

    /** All published loader versions that target [minecraftVersion], newest first. */
    fun versions(flavour: Flavour, minecraftVersion: String): List<String> {
        val xml = Http.getText(metadataUrl(flavour))
        return if (flavour == Flavour.NEOFORGE) parseNeoForgeVersions(xml, minecraftVersion)
        else parseVersions(xml, minecraftVersion)
    }

    /** Extracted so version filtering/ordering can be tested without the network. */
    fun parseVersions(xml: String, minecraftVersion: String): List<String> {
        val all = Regex("<version>([^<]+)</version>").findAll(xml).map { it.groupValues[1] }.toList()
        return all.filter { it.startsWith("$minecraftVersion-") }
            .map { it.removePrefix("$minecraftVersion-") }
            .sortedWith(VersionOrder)
            .reversed()
    }

    /**
     * NeoForge publishes bare versions (`20.4.237`) whose first two components encode the game
     * version (`1.20.4`), so they are selected by decoding instead of by a `1.20.4-` prefix.
     */
    fun parseNeoForgeVersions(xml: String, minecraftVersion: String): List<String> {
        val all = Regex("<version>([^<]+)</version>").findAll(xml).map { it.groupValues[1] }.toList()
        return all.filter { neoForgeMatches(it, minecraftVersion) }
            .sortedWith(VersionOrder)
            .reversed()
    }

    /**
     * Legacy NeoForge encodes the game version as `20.4.x` for 1.20.4, while current releases use
     * the game version directly (`26.3.x` for 26.3), so every plausible reading is accepted.
     */
    fun neoForgeMatches(loaderVersion: String, minecraftVersion: String): Boolean {
        val parts = loaderVersion.split('.')
        if (parts.size < 3 || parts[0].toIntOrNull() == null || parts[1].toIntOrNull() == null) return false
        val (major, minor) = parts[0] to parts[1]
        val candidates = mutableSetOf("$major.$minor", "1.$major.$minor")
        candidates += if (minor == "0") "1.$major" else "1.$major.$minor"
        return minecraftVersion in candidates
    }

    /** Newest version, or the one the user pinned. */
    fun resolve(flavour: Flavour, minecraftVersion: String, requested: String?): String {
        val available = versions(flavour, minecraftVersion)
        if (available.isEmpty()) {
            throw IllegalStateException(
                "${flavour.label} publishes no build for Minecraft $minecraftVersion. " +
                    "Check `${flavour.label.lowercase()} --list $minecraftVersion` for the versions that exist."
            )
        }
        if (requested == null) return available.first()
        val match = available.firstOrNull { it == requested || it.startsWith("$requested.") }
            ?: throw IllegalArgumentException(
                "${flavour.label} $requested does not target $minecraftVersion. Available: " +
                    available.take(5).joinToString(", ")
            )
        return match
    }

    private fun metadataUrl(flavour: Flavour) =
        if (flavour == Flavour.FORGE) "https://maven.minecraftforge.net/net/minecraftforge/forge/maven-metadata.xml"
        else "https://maven.neoforged.net/releases/net/neoforged/neoforge/maven-metadata.xml"

    /** Forge coordinates need the MC version twice; NeoForge's version already encodes it. */
    fun installerUrl(flavour: Flavour, minecraftVersion: String, loaderVersion: String): String =
        when (flavour) {
            Flavour.FORGE ->
                "https://maven.minecraftforge.net/net/minecraftforge/forge/$minecraftVersion-$loaderVersion/" +
                    "forge-$minecraftVersion-$loaderVersion-installer.jar"
            Flavour.NEOFORGE ->
                "https://maven.neoforged.net/releases/net/neoforged/neoforge/$loaderVersion/" +
                    "neoforge-$loaderVersion-installer.jar"
        }

    // ------------------------------------------------------------------ install

    /**
     * Installs [flavour] into the launcher's own directory tree.
     *
     * @param java executable used to run the vendor installer (same JVM the game will use)
     * @param installClient whether the vanilla client jar must already exist
     */
    fun install(
        flavour: Flavour,
        minecraftVersion: String,
        requestedLoader: String?,
        java: Path,
        keepInstaller: Boolean = false
    ): InstallResult {
        paths.createAll()
        if (!paths.versionJson(minecraftVersion).exists()) {
            throw IllegalStateException(
                "Install vanilla $minecraftVersion first — the ${flavour.label} installer patches it."
            )
        }
        val loaderVersion = resolve(flavour, minecraftVersion, requestedLoader)
        val work = Files.createTempDirectory("nex-${flavour.label.lowercase()}-")
        // Give the installer the same starting state as a real .minecraft folder.
        val seedDir = work.resolve("versions").resolve(minecraftVersion)
        Files.createDirectories(seedDir)
        Files.copy(paths.versionJson(minecraftVersion), seedDir.resolve("$minecraftVersion.json"), StandardCopyOption.REPLACE_EXISTING)
        val vanillaJar = paths.versionJar(minecraftVersion)
        if (vanillaJar.exists()) {
            Files.copy(vanillaJar, seedDir.resolve("$minecraftVersion.jar"), StandardCopyOption.REPLACE_EXISTING)
        }
        // The vendor installer refuses to run without a launcher profile file next to `versions/`.
        Files.writeString(
            work.resolve("launcher_profiles.json"),
            """{"profiles":{},"settings":{},"version":3,"clientToken":"nexlauncher"}"""
        )
        paths.libraries.toFile().walkTopDown().filter { it.isFile }.take(0).forEach { } // no-op: installer re-resolves
        val installer = work.resolve("installer.jar")
        Http.download(installerUrl(flavour, minecraftVersion, loaderVersion), installer, null, -1L)

        val log = runInstaller(java, installer, work)
        if (!log.contains("success", ignoreCase = true) && work.toFile().walkTopDown().none { it.name == "install_profile.json" }) {
            throw IllegalStateException("${flavour.label} installer did not report success:\n" + log.takeLast(2000))
        }

        // The installer writes a launcher-shaped tree; find the profile it created.
        val versionsDir = work.resolve("versions")
        if (!versionsDir.isDirectory()) {
            throw IllegalStateException("${flavour.label} installer produced no versions directory:\n" + log.takeLast(1500))
        }
        val profileDir = Files.list(versionsDir).use { stream ->
            stream.filter { it.isDirectory() }
                .filter { it.fileName.toString() != minecraftVersion }
                .findFirst().orElse(null)
        } ?: throw IllegalStateException("${flavour.label} installer wrote no version profile")

        val profileJson = profileDir.resolve(profileDir.fileName.toString() + ".json")
        if (!profileJson.exists()) throw IllegalStateException("Missing installer-generated version JSON")
        val installed = parseJson(Files.readString(profileJson))
        val installedId = installed.string("id", profileDir.fileName.toString())

        // Import the JSON under the installer's own id so its `inheritsFrom` chain stays valid.
        val targetJson = paths.versionJson(installedId)
        targetJson.parent?.let { Files.createDirectories(it) }

        val rewritten = when (installed) {
            is Json.Obj -> {
                val fields = LinkedHashMap(installed.fields)
                fields["nexlauncher"] = obj(
                    "loader" to str(flavour.label.lowercase()),
                    "loaderVersion" to str(loaderVersion),
                    "minecraftVersion" to str(minecraftVersion)
                )
                Json.Obj(fields)
            }
            else -> installed
        }
        Files.writeString(targetJson, rewritten.encode())

        // Libraries: the installer wrote the exact files its processors need.
        var copied = 0
        var bytes = 0L
        val libs = work.resolve("libraries")
        if (libs.isDirectory()) {
            libs.toFile().walkTopDown().filter { it.isFile }.forEach { file ->
                val relative = libs.relativize(file.toPath())
                // Forge ships patched client/server jars under net/minecraftforge/... — keep all of it.
                val target = paths.libraries.resolve(relative.toString())
                Files.createDirectories(target.parent)
                Files.copy(file.toPath(), target, StandardCopyOption.REPLACE_EXISTING)
                copied++
                bytes += file.length()
            }
        }

        if (!keepInstaller) {
            work.toFile().deleteRecursively()
        } else {
            println("  installer workspace kept at $work")
        }

        return InstallResult(
            versionId = installedId,
            flavour = flavour.label,
            loaderVersion = loaderVersion,
            minecraftVersion = minecraftVersion,
            librariesCopied = copied,
            bytes = bytes,
            log = log
        )
    }

    private fun runInstaller(java: Path, installer: Path, work: Path): String {
        val command = listOf(
            java.toString(), "-jar", installer.toString(),
            "--installClient", work.toAbsolutePath().toString()
        )
        val process = ProcessBuilder(command)
            .redirectErrorStream(true)
            .directory(work.toFile())
            .start()
        val output = StringBuilder()
        process.inputStream.bufferedReader().use { reader ->
            reader.forEachLine { line ->
                output.appendLine(line)
                if (output.length > 200_000) output.delete(0, 100_000)
            }
        }
        val code = process.waitFor()
        if (code != 0) {
            throw IllegalStateException("${installer.fileName} exited with $code:\n" + output.takeLast(1500))
        }
        return output.toString()
    }

    fun describe(result: InstallResult): String = buildString {
        append("${result.flavour} ${result.loaderVersion} for ${result.minecraftVersion} installed as ")
        append(result.versionId)
        append(" (")
        append(result.librariesCopied)
        append(" libraries, ")
        append(Sizes.human(result.bytes))
        append(")")
    }

    /** Numeric-aware ordering so 47.2.10 sorts above 47.2.9. */
    private object VersionOrder : Comparator<String> {
        override fun compare(a: String, b: String): Int {
            val x = a.split('.', '-')
            val y = b.split('.', '-')
            for (i in 0 until maxOf(x.size, y.size)) {
                val l = x.getOrNull(i)
                val r = y.getOrNull(i)
                if (l == null) return -1
                if (r == null) return 1
                val ln = l.toIntOrNull()
                val rn = r.toIntOrNull()
                val cmp = if (ln != null && rn != null) ln.compareTo(rn) else l.compareTo(r)
                if (cmp != 0) return cmp
            }
            return 0
        }
    }
}
