package com.nexlauncher.pc.mc

import com.nexlauncher.pc.util.Hashing
import com.nexlauncher.pc.util.Http
import com.nexlauncher.pc.util.Json
import com.nexlauncher.pc.util.LauncherPaths
import com.nexlauncher.pc.util.LibraryName
import com.nexlauncher.pc.util.Sizes
import com.nexlauncher.pc.util.bool
import com.nexlauncher.pc.util.ensureDir
import com.nexlauncher.pc.util.obj
import com.nexlauncher.pc.util.parseJson
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.io.path.exists
import kotlin.io.path.fileSize

data class RemoteFile(
    val url: String,
    val target: Path,
    val sha1: String?,
    val size: Long,
    val label: String,
    val category: String
)

data class InstallPlan(
    val meta: VersionMeta,
    val files: List<RemoteFile>,
    val assetCount: Int,
    val libraryCount: Int,
    val nativeCount: Int,
    val totalBytes: Long
)

data class InstallOptions(
    val includeClient: Boolean = true,
    val includeLibraries: Boolean = true,
    val includeAssets: Boolean = true,
    val concurrency: Int = 4,
    /** Only re-hash and re-download files that are missing or corrupt. */
    val repair: Boolean = false
)

data class InstallReport(
    val downloaded: Int,
    val skipped: Int,
    val bytes: Long,
    val seconds: Double,
    val failures: List<String>
) {
    fun summary(): String = buildString {
        append("$downloaded file(s) downloaded")
        if (skipped > 0) append(", $skipped already valid")
        append(", ${Sizes.human(bytes)} transferred in ${"%.1f".format(seconds)}s")
        if (failures.isNotEmpty()) append(" — ${failures.size} failure(s)")
    }
}

/**
 * The install pipeline: version metadata, client jar, libraries, natives classifiers,
 * the asset index and every asset object — all SHA-1 verified, all resumable.
 * Repair runs the same code in verify mode, re-downloading only what is broken.
 */
class Installer(private val paths: LauncherPaths) {

    fun meta(versionId: String, refresh: Boolean = false): VersionMeta {
        val jsonFile = paths.versionJson(versionId)
        if (!refresh && jsonFile.exists()) {
            runCatching { return VersionMeta.parse(parseJson(Files.readString(jsonFile))) }
        }
        val manifest = VersionManifest.fetch()
        val summary = manifest.find(versionId)
            ?: throw IllegalArgumentException("Minecraft $versionId is not in Mojang's manifest")
        val text = Http.getText(summary.url)
        jsonFile.parent?.ensureDir()
        Files.writeString(jsonFile, text)
        return VersionMeta.parse(parseJson(text))
    }

    /** Local-only metadata read; used by the launcher UI so startup never needs the network. */
    fun localMeta(versionId: String): VersionMeta? {
        val jsonFile = paths.versionJson(versionId)
        if (!jsonFile.exists()) return null
        return runCatching { VersionMeta.parse(parseJson(Files.readString(jsonFile))) }.getOrNull()
    }

    fun plan(meta: VersionMeta, includeAssets: Boolean = true): InstallPlan {
        val files = ArrayList<RemoteFile>()
        var natives = 0

        meta.client?.let { client ->
            if (client.size > 0 || client.url.isNotEmpty()) {
                files += RemoteFile(client.url, paths.versionJar(meta.id), client.sha1, client.size, "${meta.id}.jar", "client")
            }
        }

        for (library in meta.libraries) {
            if (!Rules.allows(library.rules)) continue
            val coordinates = LibraryName.parse(library.name) ?: continue
            library.artifact?.let { artifact ->
                files += RemoteFile(
                    url = artifact.url,
                    target = paths.libraries.resolve(coordinates.relativePath),
                    sha1 = artifact.sha1,
                    size = artifact.size,
                    label = coordinates.fileName,
                    category = "library"
                )
            }
            val native = library.nativeDownload()
            if (native != null) {
                natives++
                val nativeName = coordinates.copy(classifier = library.nativeClassifier(), extension = "jar")
                files += RemoteFile(
                    url = native.url,
                    target = paths.libraries.resolve(nativeName.relativePath),
                    sha1 = native.sha1,
                    size = native.size,
                    label = nativeName.fileName,
                    category = "native"
                )
            }
        }

        var assetCount = 0
        val assetIndex = meta.assetIndex
        if (includeAssets && assetIndex != null) {
            files += RemoteFile(assetIndex.url, paths.assetIndexFile(assetIndex.id), assetIndex.sha1, assetIndex.size, "assets/${assetIndex.id}.json", "index")
            ensureAssetIndexFile(meta)
            val index = assetIndex(meta)
            if (index != null) {
                for ((name, entry) in index.objects) {
                    files += RemoteFile(
                        url = entry.url,
                        target = paths.objectFile(entry.hash),
                        sha1 = entry.hash,
                        size = entry.size,
                        label = name,
                        category = "asset"
                    )
                    assetCount++
                }
            }
        }

        return InstallPlan(
            meta = meta,
            files = files,
            assetCount = assetCount,
            libraryCount = meta.libraries.count { Rules.allows(it.rules) },
            nativeCount = natives,
            totalBytes = files.sumOf { if (it.size > 0) it.size else 0L }
        )
    }

    fun install(
        meta: VersionMeta,
        options: InstallOptions = InstallOptions(),
        onProgress: (done: Int, total: Int, bytes: Long) -> Unit = { _, _, _ -> }
    ): InstallReport {
        paths.createAll()
        val started = System.nanoTime()
        val plan = plan(meta, options.includeAssets)
        val selected = plan.files.filter { file ->
            when (file.category) {
                "client" -> options.includeClient
                "asset", "index" -> options.includeAssets
                else -> options.includeLibraries
            }
        }

        val downloaded = AtomicInteger()
        val skipped = AtomicInteger()
        val bytes = AtomicLong()
        val failures = java.util.Collections.synchronizedList(ArrayList<String>())
        val done = AtomicInteger()

        val pool = Executors.newFixedThreadPool(options.concurrency.coerceIn(1, 16)) { runnable ->
            Thread(runnable, "nex-download").apply { isDaemon = true }
        }
        try {
            for (file in selected) {
                pool.submit {
                    try {
                        val transferred = Http.download(file.url, file.target, file.sha1, file.size)
                        if (transferred) {
                            downloaded.incrementAndGet()
                            bytes.addAndGet(if (file.size > 0) file.size else file.target.fileSize())
                        } else {
                            skipped.incrementAndGet()
                        }
                    } catch (error: Exception) {
                        failures += "${file.label}: ${error.message}"
                    } finally {
                        onProgress(done.incrementAndGet(), selected.size, bytes.get())
                    }
                }
            }
        } finally {
            pool.shutdown()
            pool.awaitTermination(2, TimeUnit.HOURS)
        }

        // Legacy versions read assets from a folder tree instead of the hashed store.
        if (options.includeAssets) installLegacyAssets(meta)

        return InstallReport(
            downloaded = downloaded.get(),
            skipped = skipped.get(),
            bytes = bytes.get(),
            seconds = (System.nanoTime() - started) / 1_000_000_000.0,
            failures = failures.toList()
        )
    }

    data class AssetObject(val hash: String, val size: Long, val url: String) {
        val path: String get() = "${hash.take(2)}/$hash"
    }

    data class AssetIndex(val objects: Map<String, AssetObject>, val virtual: Boolean)

    /** The asset index is small (about 1 MB) and every asset URL is derived from it, so a
     *  plan cannot be complete without it. Fetch it once, then parse. */
    private fun ensureAssetIndexFile(meta: VersionMeta) {
        val reference = meta.assetIndex ?: return
        val file = paths.assetIndexFile(reference.id)
        if (file.exists()) return
        runCatching {
            Http.download(reference.url, file, reference.sha1, reference.size)
        }
    }

    fun assetIndex(meta: VersionMeta): AssetIndex? {
        val reference = meta.assetIndex ?: return null
        val file = paths.assetIndexFile(reference.id)
        val json: Json = if (file.exists()) {
            runCatching { parseJson(Files.readString(file)) }.getOrNull() ?: return null
        } else {
            return null
        }
        val objects = LinkedHashMap<String, AssetObject>()
        json.obj("objects")?.let { objectJson ->
            for ((name, value) in (objectJson as Json.Obj).fields) {
                val hash = value.string("hash")
                if (hash.isEmpty()) continue
                objects[name] = AssetObject(
                    hash = hash,
                    size = value.long("size", -1L),
                    url = "https://resources.download.minecraft.net/${hash.take(2)}/$hash"
                )
            }
        }
        return AssetIndex(objects, json.bool("virtual") || json.bool("map_to_resources"))
    }

    fun verify(meta: VersionMeta): List<String> {
        val broken = ArrayList<String>()
        for (file in plan(meta).files) {
            if (!file.target.exists()) {
                broken += "${file.label} (missing)"
                continue
            }
            if (file.sha1 != null && Hashing.sha1(file.target) != file.sha1) {
                broken += "${file.label} (hash mismatch)"
            }
        }
        return broken
    }

    private fun installLegacyAssets(meta: VersionMeta) {
        val index = assetIndex(meta) ?: return
        if (!index.virtual) return
        val root = paths.assets.resolve("virtual").resolve(meta.assetIndex?.id ?: meta.assets).ensureDir()
        for ((name, entry) in index.objects) {
            val source = paths.objectFile(entry.hash)
            if (!source.exists()) continue
            val target = root.resolve(name)
            target.parent?.ensureDir()
            runCatching {
                if (!target.exists() || target.fileSize() != source.fileSize()) {
                    Files.copy(source, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
                }
            }
        }
    }
}
