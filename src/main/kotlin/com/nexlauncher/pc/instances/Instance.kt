package com.nexlauncher.pc.instances

import com.nexlauncher.pc.util.Json
import com.nexlauncher.pc.util.LauncherPaths
import com.nexlauncher.pc.util.arr
import com.nexlauncher.pc.util.bool
import com.nexlauncher.pc.util.ensureDir
import com.nexlauncher.pc.util.num
import com.nexlauncher.pc.util.obj
import com.nexlauncher.pc.util.parseJson
import com.nexlauncher.pc.util.sanitizeInstanceName
import com.nexlauncher.pc.util.str
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import kotlin.io.path.exists

/**
 * One isolated profile: its own game directory, mods, options, logs and RAM settings.
 * Instances are files, which makes them portable and lets the user copy one to another PC.
 */
data class Instance(
    val name: String,
    val versionId: String,
    val minecraftVersion: String? = null,
    val loader: String? = null,
    val loaderVersion: String? = null,
    val createdAt: String = Instant.now().toString(),
    val lastPlayed: String? = null,
    val memoryMb: Int = 4096,
    val javaPath: String? = null,
    val jvmArgs: String = "",
    val resolutionWidth: Int = 0,
    val resolutionHeight: Int = 0,
    val fullscreen: Boolean = false,
    val notes: String = ""
) {
    val baseVersion: String
        get() = minecraftVersion?.takeIf { it.isNotBlank() }
            ?: Regex("fabric-loader-[^-]+-(.+)").find(versionId)?.groupValues?.get(1)
            ?: versionId

    fun toJson(): Json = obj(
        "name" to str(name),
        "versionId" to str(versionId),
        "minecraftVersion" to str(minecraftVersion),
        "loader" to str(loader),
        "loaderVersion" to str(loaderVersion),
        "createdAt" to str(createdAt),
        "lastPlayed" to str(lastPlayed),
        "memoryMb" to num(memoryMb),
        "javaPath" to str(javaPath),
        "jvmArgs" to str(jvmArgs),
        "resolutionWidth" to num(resolutionWidth),
        "resolutionHeight" to num(resolutionHeight),
        "fullscreen" to com.nexlauncher.pc.util.bool(fullscreen),
        "notes" to str(notes)
    )

    companion object {
        fun fromJson(json: Json): Instance = Instance(
            name = json.string("name"),
            versionId = json.string("versionId"),
            minecraftVersion = json.string("minecraftVersion").ifBlank { null },
            loader = json.string("loader").ifBlank { null },
            loaderVersion = json.string("loaderVersion").ifBlank { null },
            createdAt = json.string("createdAt", Instant.now().toString()),
            lastPlayed = json.string("lastPlayed").ifBlank { null },
            memoryMb = json.int("memoryMb", 4096),
            javaPath = json.string("javaPath").ifBlank { null },
            jvmArgs = json.string("jvmArgs"),
            resolutionWidth = json.int("resolutionWidth", 0),
            resolutionHeight = json.int("resolutionHeight", 0),
            fullscreen = json.bool("fullscreen"),
            notes = json.string("notes")
        )
    }
}

data class InstancePaths(
    val root: Path,
    val gameDir: Path,
    val natives: Path,
    val mods: Path,
    val resourcePacks: Path,
    val shaderPacks: Path,
    val saves: Path,
    val logs: Path,
    val configFile: Path
) {
    fun createAll(): InstancePaths {
        listOf(root, gameDir, natives, mods, resourcePacks, shaderPacks, saves, logs).forEach { it.ensureDir() }
        return this
    }
}

/** Persistent list of instances stored in `launcher.json`-adjacent `instances.json`. */
class InstanceStore(private val paths: LauncherPaths) {

    private val storeFile: Path get() = paths.home.resolve("instances.json")

    fun pathsFor(name: String): InstancePaths {
        val safe = sanitizeInstanceName(name)
        val root = paths.instanceRoot(safe)
        return InstancePaths(
            root = root,
            gameDir = root,
            natives = root.resolve(".natives"),
            mods = root.resolve("mods"),
            resourcePacks = root.resolve("resourcepacks"),
            shaderPacks = root.resolve("shaderpacks"),
            saves = root.resolve("saves"),
            logs = root.resolve("logs"),
            configFile = root.resolve("instance.json")
        )
    }

    fun list(): List<Instance> {
        if (!storeFile.exists()) return emptyList()
        return runCatching {
            parseJson(Files.readString(storeFile)).array("instances").map(Instance::fromJson)
        }.getOrElse { emptyList() }
    }

    fun find(name: String): Instance? = list().firstOrNull { it.name == name }

    fun save(instance: Instance): Instance {
        paths.createAll()
        val all = list().filterNot { it.name == instance.name } + instance
        write(all.sortedBy { it.name.lowercase() })
        pathsFor(instance.name).createAll()
        Files.writeString(pathsFor(instance.name).configFile, instance.toJson().encode())
        return instance
    }

    fun update(name: String, transform: (Instance) -> Instance): Instance? {
        val existing = find(name) ?: return null
        val updated = transform(existing)
        return save(updated.copy(name = existing.name))
    }

    fun delete(name: String): Boolean {
        val existing = find(name) ?: return false
        write(list().filterNot { it.name == existing.name })
        val root = pathsFor(name).root
        if (root.exists()) root.toFile().deleteRecursively()
        return true
    }

    fun touch(name: String) {
        update(name) { it.copy(lastPlayed = Instant.now().toString()) }
    }

    private fun write(instances: List<Instance>) {
        storeFile.parent?.ensureDir()
        val json = obj("instances" to arr(instances.map { it.toJson() }))
        Files.writeString(storeFile, json.encode())
    }
}
