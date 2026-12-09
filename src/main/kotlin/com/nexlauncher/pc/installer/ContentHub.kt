package com.nexlauncher.pc.installer

import com.nexlauncher.pc.instances.Instance
import com.nexlauncher.pc.instances.InstanceStore
import com.nexlauncher.pc.modpacks.ModpackService
import com.nexlauncher.pc.util.Hashing
import com.nexlauncher.pc.util.Http
import com.nexlauncher.pc.util.Json
import com.nexlauncher.pc.util.LauncherPaths
import com.nexlauncher.pc.util.VersionInfo
import com.nexlauncher.pc.util.arr
import com.nexlauncher.pc.util.ensureDir
import com.nexlauncher.pc.util.num
import com.nexlauncher.pc.util.obj
import com.nexlauncher.pc.util.parseJson
import com.nexlauncher.pc.util.str
import java.io.IOException
import java.net.URLEncoder
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlin.io.path.exists
import kotlin.io.path.fileSize
import kotlin.io.path.name

/**
 * Installer backend: Modrinth browsing plus real installs into an instance.
 *
 * Mods, resource packs and shaders go to their own folder inside the instance, required
 * dependencies are resolved on Modrinth (never invented), every file is hash-verified, and
 * installed projects are recorded in `.nexlauncher-content.json` so update and uninstall
 * work on the files we actually wrote. Modpacks reuse [ModpackService].
 *
 * Worlds are local: Modrinth has no "world" project type (the API returns none), so worlds
 * are imported from a zip, downloaded from a direct URL, exported, renamed and deleted here.
 */
class ContentHub(
    private val paths: LauncherPaths,
    private val instances: InstanceStore,
    private val modpacks: ModpackService
) {
    private val headers = mapOf("User-Agent" to "${VersionInfo.launcherName}/${VersionInfo.version}")

    // ---------------------------------------------------------------- models

    data class HubProject(
        val id: String,
        val slug: String,
        val title: String,
        val description: String,
        val author: String,
        val iconUrl: String,
        val downloads: Long,
        val categories: List<String>,
        val gameVersions: List<String>,
        val loaders: List<String>,
        val updated: String,
        val kind: ContentKind,
        val gallery: List<String> = emptyList(),
        val body: String = "",
        val license: String = ""
    )

    data class HubDependency(val projectId: String, val versionId: String?, val type: String)

    data class HubVersion(
        val id: String,
        val projectId: String,
        val name: String,
        val versionNumber: String,
        val versionType: String,
        val gameVersions: List<String>,
        val loaders: List<String>,
        val downloadUrl: String,
        val filename: String,
        val size: Long,
        val sha1: String?,
        val published: String,
        val dependencies: List<HubDependency>
    )

    data class InstalledItem(
        val projectId: String,
        val slug: String,
        val title: String,
        val kind: ContentKind,
        val versionId: String,
        val versionNumber: String,
        val relativePath: String,
        val sha1: String?,
        val installedAt: String
    )

    data class WorldItem(val name: String, val path: Path, val size: Long, val hasIcon: Boolean)

    data class InstallReport(
        val title: String,
        val files: List<String>,
        val dependencies: Int,
        val skipped: List<String> = emptyList(),
        val instance: String? = null
    )

    // ---------------------------------------------------------------- Modrinth

    fun search(
        kind: ContentKind,
        query: String,
        loader: String? = null,
        gameVersion: String? = null,
        sort: String = "downloads",
        limit: Int = 20,
        offset: Int = 0
    ): List<HubProject> {
        val type = kind.modrinthType ?: throw UnsupportedOperationException(WORLDS_MESSAGE)
        val facets = mutableListOf("[\"project_type:$type\"]")
        if (!gameVersion.isNullOrBlank()) facets += "[\"versions:$gameVersion\"]"
        if (!loader.isNullOrBlank() && kind.loaderAware) facets += "[\"categories:${loader.lowercase()}\"]"
        val index = when (sort) {
            "relevance" -> "relevance"
            "updated" -> "updated"
            "newest" -> "newest"
            "follows" -> "follows"
            else -> "downloads"
        }
        val url = "https://api.modrinth.com/v2/search?query=${enc(query)}&limit=${limit.coerceIn(1, 100)}" +
            "&offset=${offset.coerceAtLeast(0)}&index=$index&facets=${enc("[" + facets.joinToString(",") + "]")}"
        val json = Http.getJson(url, headers)
        return json.array("hits").mapNotNull { hit ->
            val id = hit.string("project_id")
            if (id.isBlank()) return@mapNotNull null
            HubProject(
                id = id,
                slug = hit.string("slug").ifBlank { id },
                title = hit.string("title"),
                description = hit.string("description"),
                author = hit.string("author"),
                iconUrl = hit.string("icon_url"),
                downloads = hit.long("downloads"),
                categories = hit.stringList("display_categories"),
                gameVersions = hit.stringList("versions"),
                loaders = hit.stringList("categories").filter { it.lowercase() in LOADERS },
                updated = hit.string("date_modified").take(10),
                kind = kind
            )
        }
    }

    fun project(kind: ContentKind, slug: String): HubProject {
        val type = kind.modrinthType ?: throw UnsupportedOperationException(WORLDS_MESSAGE)
        val json = Http.getJson("https://api.modrinth.com/v2/project/$slug", headers)
        return HubProject(
            id = json.string("id", slug),
            slug = json.string("slug", slug),
            title = json.string("title", slug),
            description = json.string("description"),
            author = "",
            iconUrl = json.string("icon_url"),
            downloads = json.long("downloads"),
            categories = json.stringList("categories"),
            gameVersions = json.stringList("game_versions"),
            loaders = json.stringList("loaders"),
            updated = json.string("updated").take(10),
            kind = kind,
            gallery = json.array("gallery").mapNotNull { (it["url"] as? Json.Str)?.value },
            body = json.string("body"),
            license = json.obj("license")?.string("id").orEmpty()
        )
    }

    fun versions(
        kind: ContentKind,
        slug: String,
        loader: String? = null,
        gameVersion: String? = null
    ): List<HubVersion> {
        if (kind.modrinthType == null) throw UnsupportedOperationException(WORLDS_MESSAGE)
        val params = mutableListOf<String>()
        if (!gameVersion.isNullOrBlank()) params += "game_versions=" + enc("[\"$gameVersion\"]")
        if (!loader.isNullOrBlank() && kind.loaderAware) params += "loaders=" + enc("[\"${loader.lowercase()}\"]")
        val suffix = if (params.isEmpty()) "" else "?" + params.joinToString("&")
        val json = Http.getJson("https://api.modrinth.com/v2/project/$slug/version$suffix", headers)
        return json.items().mapNotNull { parseVersion(it) }
    }

    /** Newest version that declares this loader and Minecraft version. */
    fun pickVersion(
        kind: ContentKind,
        slug: String,
        loader: String?,
        gameVersion: String
    ): HubVersion? = versions(kind, slug, loader, gameVersion)
        .filter { version ->
            (gameVersion.isBlank() || version.gameVersions.contains(gameVersion)) &&
                (loader.isNullOrBlank() || !kind.loaderAware || version.loaders.isEmpty() ||
                    version.loaders.any { it.equals(loader, true) })
        }
        .maxByOrNull { it.published }

    // ---------------------------------------------------------------- install

    fun install(
        instanceName: String,
        kind: ContentKind,
        slug: String,
        versionId: String? = null,
        includeDependencies: Boolean = true,
        onProgress: (String, Long, Long) -> Unit = { _, _, _ -> }
    ): InstallReport {
        val instance = instances.find(instanceName) ?: throw IllegalArgumentException("No instance named $instanceName")
        if (kind == ContentKind.MODPACK) return installModpack(instance, slug, versionId, onProgress)
        if (kind == ContentKind.WORLD) throw UnsupportedOperationException(WORLDS_MESSAGE)

        val loader = instance.loader
        val game = instance.baseVersion
        val available = versions(kind, slug, loader, game)
        val version = versionId?.let { wanted ->
            available.firstOrNull { it.id == wanted || it.versionNumber.equals(wanted, true) }
        }
            ?: available.firstOrNull { it.gameVersions.contains(game) }
            ?: available.maxByOrNull { it.published }
            ?: throw IllegalStateException("$slug has no file for Minecraft $game${loader?.let { " ($it)" } ?: ""}")

        val project = project(kind, slug)
        val written = mutableListOf<String>()
        val skipped = mutableListOf<String>()
        writeContent(instance, kind, project, version, written, skipped, onProgress)

        var dependencies = 0
        if (includeDependencies && kind == ContentKind.MOD) {
            dependencies = installDependencies(instance, version, game, loader, onProgress, mutableSetOf(project.id))
        }
        return InstallReport(project.title, written, dependencies, skipped)
    }

    private fun installModpack(
        instance: Instance,
        slug: String,
        versionId: String?,
        onProgress: (String, Long, Long) -> Unit
    ): InstallReport {
        val project = project(ContentKind.MODPACK, slug)
        val all = versions(ContentKind.MODPACK, slug)
        val version = versionId?.let { wanted ->
            all.firstOrNull { it.id == wanted || it.versionNumber.equals(wanted, true) }
        }
            ?: all.maxByOrNull { it.published }
            ?: throw IllegalStateException("$slug has no downloadable pack")
        val cache = paths.cache.resolve("modpacks").ensureDir()
        val extension = if (version.filename.endsWith(".mrpack")) ".mrpack" else ".zip"
        val pack = cache.resolve(safeFileName(project.slug) + "-" + safeFileName(version.versionNumber.ifBlank { version.id }) + extension)
        Http.download(version.downloadUrl, pack, version.sha1, version.size, headers) { done, total ->
            onProgress("modpack ${version.filename}", done, total)
        }
        val instanceName = uniqueInstanceName(project.title)
        val imported = modpacks.importPack(
            pack = pack,
            instanceName = instanceName,
            onStep = { step ->
                onProgress(step.message, step.done.toLong(), step.total.toLong())
            },
            java = currentJava()
        )
        return InstallReport(project.title, listOf(imported.instance.name), 0, imported.skipped, imported.instance.name)
    }

    private fun installDependencies(
        instance: Instance,
        version: HubVersion,
        game: String,
        loader: String?,
        onProgress: (String, Long, Long) -> Unit,
        visited: MutableSet<String>,
        depth: Int = 3
    ): Int {
        if (depth <= 0) return 0
        var count = 0
        for (dependency in version.dependencies) {
            if (!dependency.type.equals("required", true)) continue
            val projectId = dependency.projectId
            if (projectId.isBlank() || !visited.add(projectId)) continue
            try {
                val depVersions = depVersions(projectId, game, loader)
                val depVersion = dependency.versionId?.let { wanted -> depVersions.firstOrNull { it.id == wanted } }
                    ?: depVersions.firstOrNull()
                if (depVersion == null) {
                    onProgress("skip dependency $projectId (no build for $game)", 0, 0)
                    continue
                }
                val depProject = project(ContentKind.MOD, projectId)
                if (kindOfInstalled(instance, depProject.id) == true) continue
                val written = mutableListOf<String>()
                writeContent(instance, ContentKind.MOD, depProject, depVersion, written, mutableListOf(), onProgress)
                if (written.isNotEmpty()) count++
                count += installDependencies(instance, depVersion, game, loader, onProgress, visited, depth - 1)
            } catch (error: Exception) {
                onProgress("dependency $projectId failed: ${error.message}", 0, 0)
            }
        }
        return count
    }

    private fun depVersions(projectId: String, game: String, loader: String?): List<HubVersion> {
        val params = mutableListOf("game_versions=" + enc("[\"$game\"]"))
        if (!loader.isNullOrBlank()) params += "loaders=" + enc("[\"${loader.lowercase()}\"]")
        val json = Http.getJson(
            "https://api.modrinth.com/v2/project/$projectId/version?" + params.joinToString("&"),
            headers
        )
        return json.items().mapNotNull { parseVersion(it) }.maxByOrNull { it.published }?.let { listOf(it) }
            ?: emptyList()
    }

    private fun writeContent(
        instance: Instance,
        kind: ContentKind,
        project: HubProject,
        version: HubVersion,
        written: MutableList<String>,
        skipped: MutableList<String>,
        onProgress: (String, Long, Long) -> Unit
    ) {
        val gameDir = instances.pathsFor(instance.name).gameDir
        val folder = gameDir.resolve(kind.folder).ensureDir()
        val target = folder.resolve(safeFileName(version.filename.ifBlank { "${project.slug}-${version.versionNumber}.jar" }))
        val tracked = readManifest(instance)
            .firstOrNull { it.projectId == project.id && it.kind == kind }
        if (target.exists() && version.sha1 != null && Hashing.sha1(target) == version.sha1) {
            record(instance, project, kind, version, gameDir.relativize(target).toString())
            skipped += "${target.name} (already installed)"
            return
        }
        if (target.exists() && tracked != null && tracked.relativePath == gameDir.relativize(target).toString()) {
            // Same file the launcher installed: replace it instead of leaving two copies.
            Files.deleteIfExists(target)
        }
        if (target.exists()) {
            throw IOException("${target.name} already exists in ${instance.name}. Remove it first.")
        }
        Http.download(version.downloadUrl, target, version.sha1, version.size, headers) { done, total ->
            onProgress("${project.title} ${version.versionNumber}", done, total)
        }
        if (version.sha1 != null && Hashing.sha1(target) != version.sha1) {
            Files.deleteIfExists(target)
            throw IOException("Checksum mismatch for ${target.name}; nothing was installed")
        }
        if (version.size > 0 && target.fileSize() != version.size) {
            Files.deleteIfExists(target)
            throw IOException("Download of ${target.name} is incomplete; nothing was installed")
        }
        if (tracked != null && tracked.relativePath != gameDir.relativize(target).toString()) {
            Files.deleteIfExists(gameDir.resolve(tracked.relativePath))
            removeRecord(instance, tracked)
        }
        record(instance, project, kind, version, gameDir.relativize(target).toString())
        written += target.name
    }

    // ---------------------------------------------------------------- manage

    fun installed(instanceName: String): List<InstalledItem> {
        val instance = instances.find(instanceName) ?: throw IllegalArgumentException("No instance named $instanceName")
        return readManifest(instance).filter { item ->
            instances.pathsFor(instance.name).gameDir.resolve(item.relativePath).exists()
        }
    }

    fun untrackedFiles(instanceName: String, kind: ContentKind): List<String> {
        val instance = instances.find(instanceName) ?: throw IllegalArgumentException("No instance named $instanceName")
        val dir = instances.pathsFor(instance.name).gameDir.resolve(kind.folder)
        if (!dir.exists()) return emptyList()
        val tracked = readManifest(instance).filter { it.kind == kind }.map { it.relativePath }.toSet()
        return Files.list(dir).use { stream ->
            stream.filter { Files.isRegularFile(it) }
                .filter { it.name.endsWith(".jar") || it.name.endsWith(".zip") }
                .map { it.name }
                .filter { name -> tracked.none { it.endsWith("/$name") || it == name } }
                .toList()
        }.sorted()
    }

    fun kindOfInstalled(instance: Instance, projectId: String): Boolean? =
        readManifest(instance).any { it.projectId == projectId }

    fun update(
        instanceName: String,
        slug: String? = null,
        onProgress: (String, Long, Long) -> Unit = { _, _, _ -> }
    ): List<String> {
        val instance = instances.find(instanceName) ?: throw IllegalArgumentException("No instance named $instanceName")
        val items = readManifest(instance).filter { slug == null || it.slug.equals(slug, true) || it.projectId == slug }
        val messages = mutableListOf<String>()
        for (item in items) {
            if (item.kind == ContentKind.MODPACK || item.kind == ContentKind.WORLD) continue
            val newest = pickVersion(item.kind, item.projectId, instance.loader, instance.baseVersion)
            if (newest == null) {
                messages += "${item.title}: no build for ${instance.baseVersion}"
                continue
            }
            if (newest.id == item.versionId) {
                messages += "${item.title}: up to date (${item.versionNumber})"
                continue
            }
            val project = project(item.kind, item.projectId)
            val written = mutableListOf<String>()
            writeContent(instance, item.kind, project, newest, written, mutableListOf(), onProgress)
            messages += "${item.title}: ${item.versionNumber} -> ${newest.versionNumber}"
        }
        if (items.isEmpty()) messages += "Nothing installed through the installer in $instanceName"
        return messages
    }

    fun remove(instanceName: String, slug: String): String {
        val instance = instances.find(instanceName) ?: throw IllegalArgumentException("No instance named $instanceName")
        val matches = readManifest(instance).filter { it.slug.equals(slug, true) || it.projectId == slug || it.title.equals(slug, true) }
        if (matches.isEmpty()) throw IllegalArgumentException("$slug is not installed in $instanceName")
        val gameDir = instances.pathsFor(instance.name).gameDir
        matches.forEach { item ->
            Files.deleteIfExists(gameDir.resolve(item.relativePath))
            removeRecord(instance, item)
        }
        return matches.joinToString(", ") { it.title }
    }

    // ---------------------------------------------------------------- worlds

    fun worlds(instanceName: String): List<WorldItem> {
        val instance = instances.find(instanceName) ?: throw IllegalArgumentException("No instance named $instanceName")
        val dir = instances.pathsFor(instance.name).saves
        if (!dir.exists()) return emptyList()
        return Files.list(dir).use { stream ->
            stream.filter { Files.isDirectory(it) && it.resolve("level.dat").exists() }.toList()
        }.map { world ->
            WorldItem(world.name, world, folderSize(world), world.resolve("icon.png").exists())
        }.sortedBy { it.name.lowercase() }
    }

    /** Imports a world zip. Refuses to touch an existing world unless [overwrite] is true. */
    fun importWorld(
        instanceName: String,
        zip: Path,
        worldName: String? = null,
        overwrite: Boolean = false
    ): WorldItem {
        val instance = instances.find(instanceName) ?: throw IllegalArgumentException("No instance named $instanceName")
        if (!zip.exists()) throw IllegalArgumentException("No such file: $zip")
        val saves = instances.pathsFor(instance.name).saves.ensureDir()
        ZipFile(zip.toFile()).use { archive ->
            val entries = archive.entries().asSequence().toList()
            val levelEntry = entries.firstOrNull { it.name.endsWith("level.dat") }
                ?: throw IllegalArgumentException("This zip does not contain a Minecraft world (level.dat missing)")
            val prefix = levelEntry.name.removeSuffix("level.dat")
            val resolvedName = worldName?.takeIf { it.isNotBlank() }
                ?: prefix.trimEnd('/').substringAfterLast('/').ifBlank { zip.name.removeSuffix(".zip") }
            val target = uniqueWorldDir(saves, safeFileName(resolvedName), overwrite)
            entries.forEach { entry ->
                if (entry.isDirectory) return@forEach
                val relative = entry.name.removePrefix(prefix)
                if (relative.isBlank() || relative.startsWith("__MACOSX/")) return@forEach
                val destination = target.resolve(relative).normalize()
                if (!destination.startsWith(target)) throw IOException("Unsafe path in zip: ${entry.name}")
                Files.createDirectories(destination.parent)
                archive.getInputStream(entry).use { input -> Files.copy(input, destination) }
            }
            if (!target.resolve("level.dat").exists()) {
                target.toFile().deleteRecursively()
                throw IOException("World zip is incomplete: no level.dat after extraction")
            }
            return WorldItem(target.name, target, folderSize(target), target.resolve("icon.png").exists())
        }
    }

    fun downloadWorld(
        instanceName: String,
        url: String,
        worldName: String? = null,
        overwrite: Boolean = false,
        sha1: String? = null
    ): WorldItem {
        val cache = paths.cache.resolve("worlds").ensureDir()
        val file = cache.resolve(safeFileName(worldName ?: url.substringAfterLast('/').ifBlank { "world" }) + ".zip")
        Http.download(url, file, sha1, -1L, headers)
        return importWorld(instanceName, file, worldName, overwrite)
    }

    fun exportWorld(instanceName: String, world: String, output: Path): Path {
        val item = worlds(instanceName).firstOrNull { it.name.equals(world, true) }
            ?: throw IllegalArgumentException("No world named $world in $instanceName")
        if (output.exists()) throw IOException("$output already exists")
        output.parent?.ensureDir()
        ZipOutputStream(Files.newOutputStream(output)).use { zip ->
            Files.walk(item.path).use { stream ->
                stream.filter { Files.isRegularFile(it) }.forEach { file ->
                    val relative = item.path.relativize(file).toString().replace('\\', '/')
                    zip.putNextEntry(ZipEntry("${item.name}/$relative"))
                    Files.copy(file, zip)
                    zip.closeEntry()
                }
            }
        }
        return output
    }

    fun renameWorld(instanceName: String, world: String, newName: String): WorldItem {
        val item = worlds(instanceName).firstOrNull { it.name.equals(world, true) }
            ?: throw IllegalArgumentException("No world named $world in $instanceName")
        val target = item.path.resolveSibling(safeFileName(newName))
        if (target.exists()) throw IOException("A world named ${target.name} already exists")
        Files.move(item.path, target)
        return WorldItem(target.name, target, folderSize(target), target.resolve("icon.png").exists())
    }

    fun deleteWorld(instanceName: String, world: String): Boolean {
        val item = worlds(instanceName).firstOrNull { it.name.equals(world, true) }
            ?: throw IllegalArgumentException("No world named $world in $instanceName")
        item.path.toFile().deleteRecursively()
        return !item.path.exists()
    }

    private fun uniqueWorldDir(saves: Path, base: String, overwrite: Boolean): Path {
        val direct = saves.resolve(base)
        if (!direct.exists()) return direct.also { Files.createDirectories(it) }
        if (overwrite) {
            direct.toFile().deleteRecursively()
            Files.createDirectories(direct)
            return direct
        }
        var counter = 2
        while (true) {
            val candidate = saves.resolve("$base ($counter)")
            if (!candidate.exists()) return candidate.also { Files.createDirectories(it) }
            counter++
        }
    }

    // ---------------------------------------------------------------- helpers

    private fun manifestFile(instance: Instance): Path =
        instances.pathsFor(instance.name).gameDir.resolve(".nexlauncher-content.json")

    private fun readManifest(instance: Instance): List<InstalledItem> {
        val file = manifestFile(instance)
        if (!file.exists()) return emptyList()
        return runCatching {
            parseJson(Files.readString(file)).array("items").mapNotNull { item ->
                val kind = ContentKind.parse(item.string("kind")) ?: return@mapNotNull null
                InstalledItem(
                    projectId = item.string("projectId"),
                    slug = item.string("slug"),
                    title = item.string("title"),
                    kind = kind,
                    versionId = item.string("versionId"),
                    versionNumber = item.string("versionNumber"),
                    relativePath = item.string("path"),
                    sha1 = item.stringOrNull("sha1"),
                    installedAt = item.string("installedAt")
                )
            }
        }.getOrElse { emptyList() }
    }

    private fun writeManifest(instance: Instance, items: List<InstalledItem>) {
        val json = obj(
            "items" to arr(items.map { item ->
                obj(
                    "projectId" to str(item.projectId),
                    "slug" to str(item.slug),
                    "title" to str(item.title),
                    "kind" to str(item.kind.id),
                    "versionId" to str(item.versionId),
                    "versionNumber" to str(item.versionNumber),
                    "path" to str(item.relativePath),
                    "sha1" to str(item.sha1),
                    "installedAt" to str(item.installedAt)
                )
            })
        )
        val file = manifestFile(instance)
        file.parent?.ensureDir()
        Files.writeString(file, json.encode())
    }

    private fun record(
        instance: Instance,
        project: HubProject,
        kind: ContentKind,
        version: HubVersion,
        relativePath: String
    ) {
        val items = readManifest(instance)
            .filterNot { it.projectId == project.id && it.kind == kind }
            .filterNot { it.relativePath == relativePath } +
            InstalledItem(
                projectId = project.id,
                slug = project.slug,
                title = project.title,
                kind = kind,
                versionId = version.id,
                versionNumber = version.versionNumber,
                relativePath = relativePath,
                sha1 = version.sha1,
                installedAt = Instant.now().toString()
            )
        writeManifest(instance, items)
    }

    private fun removeRecord(instance: Instance, item: InstalledItem) {
        writeManifest(instance, readManifest(instance).filterNot {
            it.projectId == item.projectId && it.relativePath == item.relativePath
        })
    }

    private fun uniqueInstanceName(raw: String): String {
        var candidate = safeFileName(raw).ifBlank { "Modpack" }
        var counter = 2
        while (instances.find(candidate) != null) {
            candidate = safeFileName("$raw $counter")
            counter++
        }
        return candidate
    }

    private fun parseVersion(json: Json): HubVersion? {
        val id = json.string("id").ifBlank { return null }
        val files = json.array("files")
        val primary = files.firstOrNull { it.bool("primary") } ?: files.firstOrNull() ?: return null
        val url = primary.string("url").ifBlank { return null }
        return HubVersion(
            id = id,
            projectId = json.string("project_id"),
            name = json.string("name"),
            versionNumber = json.string("version_number"),
            versionType = json.string("version_type", "release"),
            gameVersions = json.stringList("game_versions"),
            loaders = json.stringList("loaders"),
            downloadUrl = url,
            filename = primary.string("filename").ifBlank { "$id.jar" },
            size = primary.long("size", -1L),
            sha1 = primary.obj("hashes")?.stringOrNull("sha1"),
            published = json.string("date_published"),
            dependencies = json.array("dependencies").mapNotNull { dep ->
                val projectId = dep.string("project_id")
                if (projectId.isBlank()) return@mapNotNull null
                HubDependency(projectId, dep.stringOrNull("version_id"), dep.string("dependency_type", "required"))
            }
        )
    }

    private fun folderSize(dir: Path): Long = runCatching {
        Files.walk(dir).use { stream -> stream.filter { Files.isRegularFile(it) }.mapToLong { Files.size(it) }.sum() }
    }.getOrDefault(0L)

    private fun enc(value: String): String = URLEncoder.encode(value, Charsets.UTF_8)

    /** Forge and NeoForge run their installer with the launcher's own Java. */
    private fun currentJava(): Path? {
        val home = System.getProperty("java.home") ?: return null
        val exe = if (com.nexlauncher.pc.util.Platform.isWindows) "java.exe" else "java"
        return Path.of(home, "bin", exe).takeIf { it.exists() }
    }

    companion object {
        val LOADERS = setOf("fabric", "quilt", "forge", "neoforge")
        const val WORLDS_MESSAGE =
            "Modrinth does not publish a world project type, so worlds cannot be browsed there. " +
                "Import a world zip, or install one from a direct download link."
        const val MANIFEST_NAME = ".nexlauncher-content.json"

        fun safeFileName(raw: String): String {
            val cleaned = raw.trim().replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001f]"), "-")
                .replace(Regex("\\s+"), " ").trim(' ', '.')
            return cleaned.ifBlank { "content" }.take(120)
        }
    }
}

/** What the installer can install, and where each kind lives inside an instance. */
enum class ContentKind(
    val id: String,
    val folder: String,
    val label: String,
    val modrinthType: String?
) {
    MOD("mod", "mods", "Mod", "mod"),
    MODPACK("modpack", "", "Modpack", "modpack"),
    RESOURCE_PACK("resourcepack", "resourcepacks", "Resource pack", "resourcepack"),
    SHADER("shader", "shaderpacks", "Shader", "shader"),
    WORLD("world", "saves", "World", null);

    /** Only mods and modpacks carry loader tags on Modrinth. */
    val loaderAware: Boolean get() = this == MOD || this == MODPACK

    companion object {
        fun parse(raw: String): ContentKind? {
            val key = raw.trim().lowercase().replace("_", "").replace("-", "")
            return entries.firstOrNull { it.id.replace("_", "") == key || it.name.lowercase().replace("_", "") == key }
        }
    }
}
