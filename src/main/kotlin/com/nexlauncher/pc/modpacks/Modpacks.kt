package com.nexlauncher.pc.modpacks

import com.nexlauncher.pc.instances.Instance
import com.nexlauncher.pc.instances.InstanceStore
import com.nexlauncher.pc.loaders.FabricLoader
import com.nexlauncher.pc.loaders.ForgeLoader
import com.nexlauncher.pc.mc.InstallOptions
import com.nexlauncher.pc.mc.Installer
import com.nexlauncher.pc.util.Hashing
import com.nexlauncher.pc.util.Http
import com.nexlauncher.pc.util.Json
import com.nexlauncher.pc.util.LauncherPaths
import com.nexlauncher.pc.util.arr
import com.nexlauncher.pc.util.obj
import com.nexlauncher.pc.util.parseJson
import com.nexlauncher.pc.util.str
import java.nio.file.Files
import java.time.Instant
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlin.io.path.exists
import kotlin.io.path.extension
import kotlin.io.path.name

/**
 * Modrinth modpacks (`.mrpack`) and a launcher-owned export format.
 *
 * A pack is a zip with `modrinth.index.json` plus an `overrides/` tree. Installing one means:
 * resolve the Minecraft version, install the loader it names, download every listed file into the
 * instance, then copy the overrides. Nothing is bundled — every jar is fetched from the URL the
 * pack author published.
 */
class ModpackService(
    private val paths: LauncherPaths,
    private val installer: Installer,
    private val instances: InstanceStore
) {

    data class PackFile(
        val path: String,
        val urls: List<String>,
        val sha1: String?,
        val sha512: String?,
        val size: Long
    )

    data class Manifest(
        val name: String,
        val versionId: String,
        val summary: String,
        val minecraft: String,
        val fabricLoader: String?,
        val forge: String?,
        val neoforge: String?,
        val files: List<PackFile>
    )

    data class Step(val message: String, val done: Int, val total: Int)

    data class ImportResult(
        val instance: Instance,
        val files: Int,
        val bytes: Long,
        val overrides: Int,
        val skipped: List<String>
    )

    // ------------------------------------------------------------------ read

    fun readManifest(pack: Path): Manifest {
        ZipFile(pack.toFile()).use { zip ->
            val entry = zip.getEntry("modrinth.index.json")
                ?: throw IllegalArgumentException("Not a Modrinth modpack: modrinth.index.json is missing")
            val json = parseJson(zip.getInputStream(entry).bufferedReader().readText())
            val deps = json.obj("dependencies") ?: throw IllegalArgumentException("Pack has no dependencies block")
            val files = json.array("files").mapNotNull { entryJson ->
                val path = entryJson.string("path")
                if (path.isBlank()) return@mapNotNull null
                val hashes = entryJson.obj("hashes")
                val env = entryJson.obj("env")
                if (env?.string("client") == "unsupported") return@mapNotNull null
                PackFile(
                    path = path,
                    urls = entryJson.array("downloads").mapNotNull { (it as? Json.Str)?.value },
                    sha1 = hashes?.stringOrNull("sha1"),
                    sha512 = hashes?.stringOrNull("sha512"),
                    size = entryJson.long("fileSize", -1L)
                )
            }
            return Manifest(
                name = json.string("name").ifBlank { pack.name.removeSuffix(".mrpack") },
                versionId = json.string("versionId"),
                summary = json.string("summary"),
                minecraft = deps.string("minecraft"),
                fabricLoader = deps.stringOrNull("fabric-loader"),
                forge = deps.stringOrNull("forge"),
                neoforge = deps.stringOrNull("neoforge"),
                files = files
            )
        }
    }

    // ------------------------------------------------------------------ import

    fun importPack(
        pack: Path,
        instanceName: String,
        onStep: (Step) -> Unit = {},
        java: Path? = null
    ): ImportResult {
        val manifest = readManifest(pack)
        if (manifest.minecraft.isBlank()) throw IllegalArgumentException("Pack does not name a Minecraft version")

        onStep(Step("Minecraft ${manifest.minecraft}", 0, manifest.files.size + 2))
        if (!paths.versionJson(manifest.minecraft).exists()) {
            installer.install(installer.meta(manifest.minecraft), InstallOptions(includeAssets = false))
        }

        val loaderName: String
        val versionId: String
        when {
            manifest.fabricLoader != null -> {
                val result = FabricLoader(paths).install(manifest.minecraft, manifest.fabricLoader)
                loaderName = "fabric"
                versionId = result.versionId
            }
            manifest.forge != null -> {
                val jvm = java ?: throw IllegalStateException("Forge packs need a Java runtime path")
                val result = ForgeLoader(paths).install(ForgeLoader.Flavour.FORGE, manifest.minecraft, manifest.forge, jvm)
                loaderName = "forge"
                versionId = result.versionId
            }
            manifest.neoforge != null -> {
                val jvm = java ?: throw IllegalStateException("NeoForge packs need a Java runtime path")
                val result = ForgeLoader(paths).install(ForgeLoader.Flavour.NEOFORGE, manifest.minecraft, manifest.neoforge, jvm)
                loaderName = "neoforge"
                versionId = result.versionId
            }
            else -> {
                loaderName = "vanilla"
                versionId = manifest.minecraft
            }
        }

        val existing = instances.list().firstOrNull { it.name == instanceName }
        val instance = existing ?: instances.save(
            Instance(
                name = instanceName,
                versionId = versionId,
                minecraftVersion = manifest.minecraft,
                loader = loaderName,
                loaderVersion = loaderVersionFor(manifest, loaderName),
                createdAt = Instant.now().toString()
            )
        )
        val instancePaths = instances.pathsFor(instanceName).createAll()

        var bytes = 0L
        var done = 0
        val skipped = mutableListOf<String>()
        val total = manifest.files.size

        for (file in manifest.files) {
            done++
            val destination = instancePaths.gameDir.resolve(file.path).normalize()
            if (!destination.startsWith(instancePaths.gameDir)) {
                skipped += "${file.path} (outside the instance)"
                continue
            }
            if (destination.exists() && file.sha1 != null && Hashing.sha1(destination) == file.sha1) {
                continue
            }
            var copied = false
            for (url in file.urls) {
                try {
                    Http.download(url, destination, file.sha1, file.size)
                    bytes += if (file.size > 0) file.size else Files.size(destination)
                    copied = true
                    break
                } catch (t: Throwable) {
                    onStep(Step("retry ${file.path}: ${t.message}", done, total))
                }
            }
            if (!copied) skipped += "${file.path} (no mirror answered)"
            if (done % 5 == 0 || done == total) onStep(Step("${done}/${total} files", done, total))
        }

        var overrides = 0
        ZipFile(pack.toFile()).use { zip ->
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                if (!entry.name.startsWith("overrides/") || entry.isDirectory) continue
                val relative = entry.name.removePrefix("overrides/")
                if (relative.isBlank()) continue
                val target = instancePaths.gameDir.resolve(relative).normalize()
                if (!target.startsWith(instancePaths.gameDir)) continue
                Files.createDirectories(target.parent)
                zip.getInputStream(entry).use { input -> Files.copy(input, target) }
                overrides++
            }
        }

        onStep(Step("done", total, total))
        return ImportResult(instance, done - skipped.size, bytes, overrides, skipped)
    }

    private fun loaderVersionFor(manifest: Manifest, loader: String): String? = when (loader) {
        "fabric" -> manifest.fabricLoader
        "forge" -> manifest.forge
        "neoforge" -> manifest.neoforge
        else -> null
    }

    // ------------------------------------------------------------------ export

    /**
     * Writes a `.mrpack` that references the instance's own mod files by hash. Local-only files
     * carry no download URL, which is exactly how Modrinth represents files it cannot host; our
     * importer then copies them out of `overrides/` instead of downloading.
     */
    fun exportPack(instanceName: String, output: Path): Path {
        val instance = instances.list().firstOrNull { it.name == instanceName }
            ?: throw IllegalArgumentException("No instance named $instanceName")
        val instancePaths = instances.pathsFor(instanceName)
        val modsDir = instancePaths.mods
        val mods = if (modsDir.exists()) {
            Files.list(modsDir).use { s -> s.filter { it.extension == "jar" }.toList() }
        } else emptyList()

        val filesJson = mods.map { mod ->
            val sha1 = Hashing.sha1(mod)
            obj(
                "path" to str("mods/${mod.name}"),
                "hashes" to obj("sha1" to str(sha1)),
                "fileSize" to Json.Num(Files.size(mod).toDouble()),
                "downloads" to arr(emptyList()),
                "env" to obj("client" to str("required"), "server" to str("optional"))
            )
        }

        val dependencies = linkedMapOf<String, Json>(
            "minecraft" to str(instance.baseVersion)
        )
        // Prefer the stored loader version; fall back to parsing the merged profile id.
        fun embeddedVersion(prefix: String): String? {
            val id = instance.versionId
            if (!id.startsWith(prefix)) return null
            return id.removePrefix(prefix).removeSuffix("-${instance.baseVersion}").ifBlank { null }
        }
        when (instance.loader) {
            "fabric" -> dependencies["fabric-loader"] =
                str(instance.loaderVersion ?: embeddedVersion("fabric-loader-") ?: "")
            "forge" -> dependencies["forge"] =
                str(instance.loaderVersion ?: embeddedVersion("forge-") ?: "")
            "neoforge" -> dependencies["neoforge"] =
                str(instance.loaderVersion ?: embeddedVersion("neoforge-") ?: "")
        }

        val index = obj(
            "formatVersion" to Json.Num(1.0),
            "game" to str("minecraft"),
            "versionId" to str("1.0.0"),
            "name" to str(instance.name),
            "summary" to str("Exported from NexLauncher"),
            "files" to arr(filesJson),
            "dependencies" to Json.Obj(dependencies)
        )

        Files.createDirectories(output.parent)
        ZipOutputStream(Files.newOutputStream(output)).use { zip ->
            zip.putNextEntry(ZipEntry("modrinth.index.json"))
            zip.write(index.encode().toByteArray())
            zip.closeEntry()
            mods.forEach { mod ->
                zip.putNextEntry(ZipEntry("overrides/mods/${mod.name}"))
                Files.copy(mod, zip)
                zip.closeEntry()
            }
            val configDir = instancePaths.gameDir.resolve("config")
            if (configDir.exists() && Files.isDirectory(configDir)) {
                Files.walk(configDir).use { stream ->
                    stream.filter { Files.isRegularFile(it) }.forEach { file ->
                        val relative = instancePaths.gameDir.relativize(file).toString()
                        zip.putNextEntry(ZipEntry("overrides/$relative"))
                        Files.copy(file, zip)
                        zip.closeEntry()
                    }
                }
            }
        }
        return output
    }
}
