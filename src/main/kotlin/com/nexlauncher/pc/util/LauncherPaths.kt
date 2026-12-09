package com.nexlauncher.pc.util

import java.nio.file.Path

/**
 * Directory layout. It mirrors the official launcher closely enough that an existing
 * `.minecraft` folder can be pointed at, while instances keep their own game directory
 * so two profiles cannot fight over `options.txt` or `mods/`.
 */
class LauncherPaths(val home: Path) {

    val versions: Path get() = home.resolve("versions")
    val libraries: Path get() = home.resolve("libraries")
    val assets: Path get() = home.resolve("assets")
    val indexes: Path get() = assets.resolve("indexes")
    val objects: Path get() = assets.resolve("objects")
    val instances: Path get() = home.resolve("instances")
    val runtimes: Path get() = home.resolve("runtimes")
    val logs: Path get() = home.resolve("logs")
    val cache: Path get() = home.resolve("cache")
    val downloads: Path get() = home.resolve("downloads")
    val configFile: Path get() = home.resolve("launcher.json")

    fun versionDir(id: String): Path = versions.resolve(id)
    fun versionJson(id: String): Path = versionDir(id).resolve("$id.json")
    fun versionJar(id: String): Path = versionDir(id).resolve("$id.jar")

    fun assetIndexFile(id: String): Path = indexes.resolve("$id.json")

    /** Assets are content addressed: `objects/ab/abcdef...`. */
    fun objectFile(hash: String): Path =
        objects.resolve(hash.take(2)).resolve(hash)

    fun instanceRoot(name: String): Path = instances.resolve(name)

    fun createAll(): LauncherPaths {
        listOf(versions, libraries, assets, indexes, objects, instances, runtimes, logs, cache, downloads)
            .forEach { it.ensureDir() }
        return this
    }

    companion object {
        fun resolveHome(): Path {
            val override = System.getenv("NEXLAUNCHER_HOME")
            if (!override.isNullOrBlank()) return Path.of(override)
            if (Platform.isWindows) {
                val appData = System.getenv("APPDATA")
                if (!appData.isNullOrBlank()) return Path.of(appData, "NexLauncher")
            }
            return Platform.home.resolve(".nexlauncher")
        }

        val default: LauncherPaths by lazy { LauncherPaths(resolveHome()) }
    }
}

/** File-name-safe instance id: letters, digits, dot, dash, underscore. */
fun sanitizeInstanceName(raw: String): String {
    val cleaned = raw.trim().replace(Regex("[^A-Za-z0-9._-]"), "-").trim('-', '.')
    if (cleaned.isEmpty()) throw IllegalArgumentException("Instance name must contain letters or digits")
    return cleaned.take(48)
}
