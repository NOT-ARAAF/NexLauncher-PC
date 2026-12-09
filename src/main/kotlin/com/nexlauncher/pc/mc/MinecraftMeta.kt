package com.nexlauncher.pc.mc

import com.nexlauncher.pc.util.Http
import com.nexlauncher.pc.util.Json
import com.nexlauncher.pc.util.Platform
import com.nexlauncher.pc.util.bool
import com.nexlauncher.pc.util.obj

data class VersionSummary(
    val id: String,
    val type: String,
    val url: String,
    val releaseTime: String
)

/** `version_manifest_v2.json` from Mojang. */
class VersionManifest(private val root: Json) {
    val latestRelease: String = root.obj("latest")?.string("release") ?: error("manifest has no latest.release")
    val latestSnapshot: String = root.obj("latest")?.string("snapshot") ?: latestRelease

    val versions: List<VersionSummary> = root.array("versions").mapNotNull { entry ->
        val id = entry.stringOrNull("id") ?: return@mapNotNull null
        VersionSummary(
            id = id,
            type = entry.string("type", "release"),
            url = entry.string("url"),
            releaseTime = entry.string("releaseTime")
        )
    }

    fun find(id: String): VersionSummary? = versions.firstOrNull { it.id == id }

    companion object {
        const val URL = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"

        fun fetch(): VersionManifest = VersionManifest(Http.getJson(URL))
    }
}

data class DownloadInfo(
    val url: String,
    val sha1: String?,
    val size: Long
) {
    companion object {
        fun from(json: Json?): DownloadInfo? {
            if (json == null) return null
            val url = json.stringOrNull("url") ?: return null
            return DownloadInfo(url, json.stringOrNull("sha1"), json.long("size", -1L))
        }
    }
}

data class Library(
    val name: String,
    val downloads: Map<String, DownloadInfo>,
    val natives: Map<String, String> = emptyMap(),
    val rules: List<Json> = emptyList(),
    val extractExclude: List<String> = emptyList()
) {
    /** The plain artifact (used on the classpath), if the library has one. */
    val artifact: DownloadInfo? get() = downloads["artifact"]

    /** Classifier key for the current OS, e.g. `natives-windows`. */
    fun nativeClassifier(): String? = natives[Platform.osName]?.replace("\${arch}", if (Platform.osArch == "x86") "32" else "64")

    fun nativeDownload(): DownloadInfo? {
        val classifier = nativeClassifier() ?: return null
        return downloads[classifier]
    }
}

/** One argument element: either a literal or a value guarded by rules. */
data class ArgumentEntry(val values: List<String>, val rules: List<Json>)

sealed interface VersionArguments {
    data class Modern(val jvm: List<ArgumentEntry>, val game: List<ArgumentEntry>) : VersionArguments
    data class Legacy(val minecraftArguments: String) : VersionArguments

    /** Resolved argument strings for the current platform/features. */
    fun resolveJvm(features: Set<String>): List<String>? = when (this) {
        is Modern -> jvm.flatMap { entry ->
            if (Rules.allows(entry.rules, features)) entry.values else emptyList()
        }
        is Legacy -> null
    }

    fun resolveGame(features: Set<String>): List<String> = when (this) {
        is Modern -> game.flatMap { entry ->
            if (Rules.allows(entry.rules, features)) entry.values else emptyList()
        }
        is Legacy -> minecraftArguments.split(' ').filter { it.isNotBlank() }
    }
}

data class AssetIndexRef(val id: String, val sha1: String?, val size: Long, val totalSize: Long, val url: String)

data class VersionMeta(
    val id: String,
    val type: String,
    val mainClass: String,
    val assets: String,
    val assetIndex: AssetIndexRef?,
    val downloads: Map<String, DownloadInfo>,
    val libraries: List<Library>,
    val arguments: VersionArguments,
    val javaMajorVersion: Int?,
    val minimumLauncherVersion: Int,
    val raw: Json
) {
    val client: DownloadInfo? get() = downloads["client"]

    companion object {
        fun parse(json: Json): VersionMeta {
            val libraries = json.array("libraries").map { entry ->
                val downloads = LinkedHashMap<String, DownloadInfo>()
                entry.obj("downloads")?.let { downloadsJson ->
                    (downloadsJson as Json.Obj).fields.forEach { (key, value) ->
                        if (key == "classifiers") {
                            // Pre-1.19 metadata nests native jars in downloads.classifiers.
                            (value as? Json.Obj)?.fields?.forEach { (classifier, info) ->
                                DownloadInfo.from(info)?.let { downloads[classifier] = it }
                            }
                        } else {
                            DownloadInfo.from(value)?.let { downloads[key] = it }
                        }
                    }
                }
                val natives = LinkedHashMap<String, String>()
                entry.obj("natives")?.let { nativesJson ->
                    (nativesJson as Json.Obj).fields.forEach { (key, value) ->
                        (value as? Json.Str)?.let { natives[key] = it.value }
                    }
                }
                Library(
                    name = entry.string("name"),
                    downloads = downloads,
                    natives = natives,
                    rules = entry.array("rules"),
                    extractExclude = entry.obj("extract")?.stringList("exclude").orEmpty()
                )
            }

            val argumentsJson = json.obj("arguments")
            val arguments: VersionArguments = if (argumentsJson != null) {
                VersionArguments.Modern(
                    jvm = parseArguments(argumentsJson.array("jvm")),
                    game = parseArguments(argumentsJson.array("game"))
                )
            } else {
                VersionArguments.Legacy(json.string("minecraftArguments"))
            }

            val assetIndexJson = json.obj("assetIndex")
            val assetIndex = assetIndexJson?.let {
                AssetIndexRef(
                    id = it.string("id", json.string("assets")),
                    sha1 = it.stringOrNull("sha1"),
                    size = it.long("size", -1L),
                    totalSize = it.long("totalSize", -1L),
                    url = it.string("url")
                )
            }

            val downloads = LinkedHashMap<String, DownloadInfo>()
            json.obj("downloads")?.let { downloadsJson ->
                (downloadsJson as Json.Obj).fields.forEach { (key, value) ->
                    DownloadInfo.from(value)?.let { downloads[key] = it }
                }
            }

            return VersionMeta(
                id = json.string("id"),
                type = json.string("type", "release"),
                mainClass = json.string("mainClass"),
                assets = json.string("assets", "legacy"),
                assetIndex = assetIndex,
                downloads = downloads,
                libraries = libraries,
                arguments = arguments,
                javaMajorVersion = json.obj("javaVersion")?.intOrNull("majorVersion"),
                minimumLauncherVersion = json.int("minimumLauncherVersion", 0),
                raw = json
            )
        }

        private fun parseArguments(entries: List<Json>): List<ArgumentEntry> = entries.mapNotNull { entry ->
            when (entry) {
                is Json.Str -> ArgumentEntry(listOf(entry.value), emptyList())
                is Json.Obj -> {
                    val rules = entry.array("rules")
                    val values = when (val value = entry["value"]) {
                        is Json.Str -> listOf(value.value)
                        is Json.Arr -> value.strings()
                        else -> emptyList()
                    }
                    if (values.isEmpty()) null else ArgumentEntry(values, rules)
                }
                else -> null
            }
        }
    }
}

/**
 * Mojang's rule engine. No rules means allowed; otherwise the last matching rule wins.
 * `features` carries launcher-controlled flags such as `has_custom_resolution`.
 */
object Rules {
    fun allows(rules: List<Json>, features: Set<String> = emptySet()): Boolean {
        if (rules.isEmpty()) return true
        var allowed = false
        for (rule in rules) {
            if (matches(rule, features)) {
                allowed = rule.string("action") == "allow"
            }
        }
        return allowed
    }

    private fun matches(rule: Json, features: Set<String>): Boolean {
        rule.obj("os")?.let { os ->
            val name = os.stringOrNull("name")
            if (name != null && name != Platform.osName) return false
            val arch = os.stringOrNull("arch")
            if (arch != null && arch != Platform.osArch) return false
            val version = os.stringOrNull("version")
            if (version != null && !Regex(version).containsMatchIn(Platform.osVersion)) return false
        }
        rule.obj("features")?.let { featureJson ->
            for ((key, value) in (featureJson as Json.Obj).fields) {
                val wanted = (value as? Json.Bool)?.value ?: continue
                if (wanted != features.contains(key)) return false
            }
        }
        return true
    }
}
