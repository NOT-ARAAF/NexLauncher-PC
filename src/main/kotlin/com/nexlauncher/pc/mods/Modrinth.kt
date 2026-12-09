package com.nexlauncher.pc.mods

import com.nexlauncher.pc.util.Http
import com.nexlauncher.pc.util.Json
import com.nexlauncher.pc.util.ensureDir
import com.nexlauncher.pc.util.num
import com.nexlauncher.pc.util.str
import java.nio.file.Files
import java.nio.file.Path
import java.net.URLEncoder

data class ModSearchHit(
    val slug: String,
    val title: String,
    val description: String,
    val downloads: Long,
    val categories: List<String>,
    val projectType: String
)

data class ModFile(
    val filename: String,
    val url: String,
    val size: Long,
    val sha1: String?,
    val primary: Boolean
)

data class ModVersion(
    val id: String,
    val projectId: String,
    val name: String,
    val versionNumber: String,
    val versionType: String,
    val loaders: List<String>,
    val gameVersions: List<String>,
    val files: List<ModFile>,
    val downloadUrl: String?
) {
    val primaryFile: ModFile? get() = files.firstOrNull { it.primary } ?: files.firstOrNull()
}

/**
 * Modrinth v2 client. Used for browsing and for the performance optimiser, which asks
 * Modrinth for a version that explicitly declares support for the target loader and
 * Minecraft version instead of trusting a hard-coded list.
 */
/** What the optimiser needs from a mod source; Modrinth is the default implementation. */
interface ModSource {
    fun bestVersion(slug: String, loader: String, gameVersion: String): ModVersion?
    fun download(version: ModVersion, targetDir: Path, keepFilename: Boolean = true): Path
}

class Modrinth(private val userAgent: String = "NexLauncherPC/0.1.0") : ModSource {

    private val headers = mapOf("User-Agent" to userAgent)

    fun search(
        query: String,
        projectType: String = "mod",
        loader: String? = null,
        gameVersion: String? = null,
        limit: Int = 10
    ): List<ModSearchHit> {
        val facetGroups = ArrayList<String>()
        facetGroups += "[\"project_type:$projectType\"]"
        loader?.let { facetGroups += "[\"categories:$it\"]" }
        gameVersion?.let { facetGroups += "[\"versions:$it\"]" }
        val facets = "[" + facetGroups.joinToString(",") + "]"
        val url = buildString {
            append("https://api.modrinth.com/v2/search?limit=$limit&index=relevance")
            append("&query=").append(URLEncoder.encode(query, Charsets.UTF_8))
            append("&facets=").append(URLEncoder.encode(facets, Charsets.UTF_8))
        }
        val json = com.nexlauncher.pc.util.parseJson(Http.getText(url, headers))
        return json.array("hits").mapNotNull { hit ->
            val slug = hit.string("slug").ifEmpty { hit.string("project_id") }
            if (slug.isEmpty()) return@mapNotNull null
            ModSearchHit(
                slug = slug,
                title = hit.string("title"),
                description = hit.string("description"),
                downloads = hit.long("downloads", 0L),
                categories = hit.stringList("categories"),
                projectType = hit.string("project_type", projectType)
            )
        }
    }

    fun versions(slug: String, loader: String? = null, gameVersion: String? = null): List<ModVersion> {
        val url = buildString {
            append("https://api.modrinth.com/v2/project/").append(slug).append("/version")
            val params = ArrayList<String>()
            loader?.let { params += "loaders=" + URLEncoder.encode("[\"$it\"]", Charsets.UTF_8) }
            gameVersion?.let { params += "game_versions=" + URLEncoder.encode("[\"$it\"]", Charsets.UTF_8) }
            if (params.isNotEmpty()) append("?").append(params.joinToString("&"))
        }
        val json = com.nexlauncher.pc.util.parseJson(Http.getText(url, headers))
        return json.items().mapNotNull { parseVersion(it) }
    }

    /** Newest version that declares support for this loader + Minecraft version, or null. */
    override fun bestVersion(slug: String, loader: String, gameVersion: String): ModVersion? =
        versions(slug, loader, gameVersion)
            .filter { version ->
                version.gameVersions.contains(gameVersion) &&
                    version.loaders.any { it.equals(loader, ignoreCase = true) }
            }
            .sortedByDescending { it.id }
            .firstOrNull { it.primaryFile != null }

    override fun download(version: ModVersion, targetDir: Path, keepFilename: Boolean): Path {
        val file = version.primaryFile ?: throw IllegalArgumentException("${version.name} has no downloadable file")
        targetDir.ensureDir()
        val target = targetDir.resolve(if (keepFilename) file.filename else "${version.id}.jar")
        Http.download(file.url, target, file.sha1, file.size, headers = headers)
        return target
    }

    fun projectJson(slug: String): Json =
        com.nexlauncher.pc.util.parseJson(Http.getText("https://api.modrinth.com/v2/project/$slug", headers))

    private fun parseVersion(json: Json): ModVersion? {
        val id = json.string("id").ifEmpty { return null }
        val files = json.array("files").mapNotNull { file ->
            val url = file.string("url").ifEmpty { return@mapNotNull null }
            ModFile(
                filename = file.string("filename"),
                url = url,
                size = file.long("size", -1L),
                sha1 = file.obj("hashes")?.string("sha1"),
                primary = file.bool("primary")
            )
        }
        val downloadUrl = json.stringOrNull("download_url") ?: files.firstOrNull()?.url
        return ModVersion(
            id = id,
            projectId = json.string("project_id"),
            name = json.string("name"),
            versionNumber = json.string("version_number"),
            versionType = json.string("version_type", "release"),
            loaders = json.stringList("loaders"),
            gameVersions = json.stringList("game_versions"),
            files = files,
            downloadUrl = downloadUrl
        )
    }
}

private fun Json.array(key: String): List<Json> = (this[key] as? Json.Arr)?.items.orEmpty()
