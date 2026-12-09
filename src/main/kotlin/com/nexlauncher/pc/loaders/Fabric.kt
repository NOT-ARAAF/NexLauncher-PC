package com.nexlauncher.pc.loaders

import com.nexlauncher.pc.util.Hashing
import com.nexlauncher.pc.util.Http
import com.nexlauncher.pc.util.Json
import com.nexlauncher.pc.util.LauncherPaths
import com.nexlauncher.pc.util.LibraryName
import com.nexlauncher.pc.util.Sizes
import com.nexlauncher.pc.util.arr
import com.nexlauncher.pc.util.ensureDir
import com.nexlauncher.pc.util.obj
import com.nexlauncher.pc.util.parseJson
import com.nexlauncher.pc.util.str
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.exists

data class FabricInstallResult(
    val versionId: String,
    val loaderVersion: String,
    val libraries: Int,
    val bytes: Long
)

/**
 * Fabric and Quilt both publish a loader profile that can be merged into a vanilla
 * version document. Merging (instead of launching through a separate wrapper) keeps one
 * metadata source for the launcher, the installer and the mod manager.
 */
class FabricLoader(private val paths: LauncherPaths) {

    fun loaderVersions(minecraftVersion: String): List<Pair<String, Boolean>> {
        val json = Http.getJson("https://meta.fabricmc.net/v2/versions/loader/$minecraftVersion")
        return json.items().mapNotNull { entry ->
            val loader = entry.obj("loader") ?: return@mapNotNull null
            val version = loader.string("version").ifEmpty { return@mapNotNull null }
            version to loader.bool("stable")
        }
    }

    fun install(minecraftVersion: String, requestedLoader: String? = null): FabricInstallResult {
        paths.createAll()
        val available = loaderVersions(minecraftVersion)
        if (available.isEmpty()) throw IllegalStateException("Fabric has no loader for Minecraft $minecraftVersion yet")
        val loaderVersion = requestedLoader
            ?: available.firstOrNull { it.second }?.first
            ?: available.first().first
        if (available.none { it.first == loaderVersion }) {
            throw IllegalArgumentException("Fabric loader $loaderVersion does not support $minecraftVersion")
        }

        val profileFile = "https://meta.fabricmc.net/v2/versions/loader/$minecraftVersion/$loaderVersion/profile/json"
        val profile = Http.getJson(profileFile)

        val vanillaJson = paths.versionJson(minecraftVersion)
        if (!vanillaJson.exists()) {
            throw IllegalStateException("Install vanilla $minecraftVersion first (install $minecraftVersion)")
        }
        val vanilla = parseJson(Files.readString(vanillaJson))

        val mergedId = "fabric-loader-$loaderVersion-$minecraftVersion"
        val mergedLibraries = (vanilla.array("libraries") + profile.array("libraries"))
        val profileArguments = profile.obj("arguments")
        val vanillaArguments = vanilla.obj("arguments")

        val mergedArguments: Json = if (vanillaArguments != null) {
            val game = (vanillaArguments.array("game") + (profileArguments?.array("game") ?: emptyList()))
            val jvm = (vanillaArguments.array("jvm") + (profileArguments?.array("jvm") ?: emptyList()))
            obj("game" to arr(game), "jvm" to arr(jvm))
        } else {
            // Legacy versions keep their single argument string and get the profile's JVM additions only.
            vanillaArguments ?: obj()
        }

        val fields = LinkedHashMap<String, Json>()
        (vanilla as? Json.Obj)?.fields?.let { fields.putAll(it) }
        fields["id"] = str(mergedId)
        fields["mainClass"] = str(profile.string("mainClass", vanilla.string("mainClass")))
        fields["libraries"] = arr(mergedLibraries)
        if (mergedArguments is Json.Obj && mergedArguments.fields.isNotEmpty()) {
            fields["arguments"] = mergedArguments
        }
        fields["nexlauncher"] = obj(
            "loader" to str("fabric"),
            "loaderVersion" to str(loaderVersion),
            "minecraftVersion" to str(minecraftVersion)
        )

        val merged = Json.Obj(fields)
        val target = paths.versionJson(mergedId)
        target.parent?.ensureDir()
        Files.writeString(target, merged.encode())

        var bytes = 0L
        var count = 0
        for (library in profile.array("libraries")) {
            val name = library.string("name")
            // Fabric's profile gives a Maven *base* URL (https://maven.fabricmc.net/), not a file URL.
            val baseUrl = library.stringOrNull("url")?.trimEnd('/') ?: continue
            val coordinates = LibraryName.parse(name) ?: continue
            val destination: Path = paths.libraries.resolve(coordinates.relativePath)
            val sha1 = library.stringOrNull("sha1")
            if (sha1 != null && destination.exists() && Hashing.sha1(destination) == sha1) continue
            Http.download("$baseUrl/${coordinates.relativePath}", destination, sha1, library.long("size", -1L))
            bytes += if (library.long("size", -1L) > 0) library.long("size", -1L) else 0L
            count++
        }

        return FabricInstallResult(mergedId, loaderVersion, count, bytes)
    }

    fun describe(result: FabricInstallResult): String =
        "Fabric ${result.loaderVersion} merged into ${result.versionId} (${result.libraries} libraries, ${Sizes.human(result.bytes)})"
}
