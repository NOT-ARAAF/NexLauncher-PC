package com.nexlauncher.pc

import com.nexlauncher.pc.cosmetics.Wardrobe
import com.nexlauncher.pc.instances.Instance
import com.nexlauncher.pc.instances.InstanceStore
import com.nexlauncher.pc.installer.ContentHub
import com.nexlauncher.pc.installer.ContentKind
import com.nexlauncher.pc.mc.Account
import com.nexlauncher.pc.mc.InstallOptions
import com.nexlauncher.pc.mc.Installer
import com.nexlauncher.pc.mc.LaunchPlanner
import com.nexlauncher.pc.mc.Rules
import com.nexlauncher.pc.mc.VersionMeta
import com.nexlauncher.pc.loaders.ForgeLoader
import com.nexlauncher.pc.modpacks.ModpackService
import com.nexlauncher.pc.mods.ModSource
import com.nexlauncher.pc.mods.ModVersion
import com.nexlauncher.pc.perf.OptimizationCandidate
import com.nexlauncher.pc.perf.OptionsFile
import com.nexlauncher.pc.perf.Optimizer
import com.nexlauncher.pc.perf.Presets
import com.nexlauncher.pc.util.Json
import com.nexlauncher.pc.util.LauncherPaths
import com.nexlauncher.pc.util.LibraryName
import com.nexlauncher.pc.util.Sizes
import com.nexlauncher.pc.util.arr
import com.nexlauncher.pc.util.obj
import com.nexlauncher.pc.util.parseJson
import com.nexlauncher.pc.util.str
import kotlin.io.path.exists
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files
import java.nio.file.Path

class JsonTest {
    @Test
    fun parsesNestedManifestShape() {
        val text = """
            {"latest":{"release":"1.21.4","snapshot":"25w03a"},
             "versions":[{"id":"1.21.4","type":"release","url":"https://x","releaseTime":"2024-12-03T10:12:57+00:00"}]}
        """.trimIndent()
        val json = parseJson(text)
        assertEquals("1.21.4", json.obj("latest")?.string("release"))
        assertEquals(1, json.array("versions").size)
        assertEquals("release", json.array("versions").first().string("type"))
    }

    @Test
    fun handlesEscapesAndUnicode() {
        val json = parseJson("""{"s":"a\"b\\c\n\u00e9\t"}""")
        assertEquals("a\"b\\c\né\t", json.string("s"))
    }

    @Test
    fun encodesWhatItParses() {
        val original = parseJson("""{"a":[1,true,null,"x"],"b":{"c":2.5}}""")
        val round = parseJson(original.encode())
        assertEquals("x", round.array("a")[3].let { (it as Json.Str).value })
        assertEquals(2.5, (round.obj("b")!!["c"] as Json.Num).value, 0.0001)
    }

    @Test(expected = Exception::class)
    fun rejectsTruncatedInput() {
        parseJson("""{"a":""")
    }
}

class LibraryNameTest {
    @Test
    fun buildsMavenPath() {
        val library = LibraryName.parse("org.lwjgl:lwjgl:3.3.3")!!
        assertEquals("org/lwjgl/lwjgl/3.3.3/lwjgl-3.3.3.jar", library.relativePath)
    }

    @Test
    fun handlesClassifierAndExtension() {
        val native = LibraryName.parse("org.lwjgl:lwjgl:3.3.3:natives-windows")!!
        assertEquals("org/lwjgl/lwjgl/3.3.3/lwjgl-3.3.3-natives-windows.jar", native.relativePath)
        val zip = LibraryName.parse("com.example:lib:1.0@zip")!!
        assertEquals("lib-1.0.zip", zip.fileName)
    }

    @Test
    fun rejectsGarbage() {
        assertNull(LibraryName.parse(""))
        assertNull(LibraryName.parse("just-a-name"))
    }
}

class RulesTest {
    @Test
    fun emptyRulesAllow() {
        assertTrue(Rules.allows(emptyList()))
    }

    @Test
    fun disallowBeatsEarlierAllow() {
        val rules = parseJson(
            """[{"action":"allow"},{"action":"disallow","os":{"name":"linux"}}]"""
        ).items()
        val allowed = Rules.allows(rules)
        // Platform under test is Linux here, so the last matching rule disallows.
        assertEquals(com.nexlauncher.pc.util.Platform.osName != "linux", allowed)
    }

    @Test
    fun featureRulesRequireTheFeature() {
        val rules = parseJson("""[{"action":"allow","features":{"has_custom_resolution":true}}]""").items()
        assertFalse(Rules.allows(rules))
        assertTrue(Rules.allows(rules, setOf("has_custom_resolution")))
    }
}

private fun libraryJson(name: String, path: String) =
    """{"name":"$name","downloads":{"artifact":{"url":"https://example.invalid/$path","sha1":"00","size":10}}}"""

private fun modernVersionJson(extraLibraries: String = "") = """
{
  "id":"1.21.4",
  "type":"release",
  "mainClass":"net.minecraft.client.main.Main",
  "assets":"17",
  "assetIndex":{"id":"17","sha1":"aa","size":100,"totalSize":1000,"url":"https://example.invalid/index.json"},
  "downloads":{"client":{"url":"https://example.invalid/client.jar","sha1":"bb","size":200}},
  "javaVersion":{"majorVersion":21},
  "libraries":[
    ${libraryJson("com.mojang:logging:1.1.1", "logging.jar")},
    ${libraryJson("org.lwjgl:lwjgl:3.3.3", "lwjgl.jar")}
    $extraLibraries
  ],
  "arguments":{
    "jvm":["-Djava.library.path=${'$'}{natives_directory}","-cp","${'$'}{classpath}"],
    "game":["--username","${'$'}{auth_player_name}","--version","${'$'}{version_name}","--gameDir","${'$'}{game_directory}","--assetsDir","${'$'}{assets_root}","--assetIndex","${'$'}{assets_index_name}","--accessToken","${'$'}{auth_access_token}",
      {"rules":[{"action":"allow","features":{"has_custom_resolution":true}}],"value":["--width","${'$'}{resolution_width}","--height","${'$'}{resolution_height}"]}]
  }
}
""".trimIndent()

class VersionMetaTest {
    @Test
    fun parsesModernMetadata() {
        val meta = VersionMeta.parse(parseJson(modernVersionJson()))
        assertEquals("net.minecraft.client.main.Main", meta.mainClass)
        assertEquals(2, meta.libraries.size)
        assertEquals(21, meta.javaMajorVersion)
        val game = meta.arguments.resolveGame(emptySet())
        assertTrue(game.contains("--username"))
        assertEquals("17", meta.assetIndex?.id)
    }

    @Test
    fun flattensLegacyNativeClassifiers() {
        val json = parseJson(
            """{"id":"1.8.9","mainClass":"net.minecraft.client.main.Main","libraries":[
                 {"name":"org.lwjgl.lwjgl:lwjgl-platform:2.9.4",
                  "downloads":{"artifact":{"url":"artifact","sha1":"a","size":1},
                               "classifiers":{"natives-linux":{"url":"linux-native","sha1":"b","size":2},
                                              "natives-windows":{"url":"windows-native","sha1":"c","size":3}}},
                  "natives":{"linux":"natives-linux","windows":"natives-windows"}}
               ]}"""
        )
        val meta = VersionMeta.parse(json)
        val library = meta.libraries.first()
        // The classifier depends on the OS the tests run on, so ask the engine for it.
        val expected = if (com.nexlauncher.pc.util.Platform.osName == "linux") "natives-linux" else "natives-windows"
        assertEquals(expected, library.nativeClassifier())
        assertEquals(if (expected == "natives-linux") "linux-native" else "windows-native", library.nativeDownload()?.url)
    }

    @Test
    fun fallsBackToLegacyArguments() {
        val legacy = parseJson(
            """{"id":"1.8.9","type":"release","mainClass":"net.minecraft.client.main.Main",
                "minecraftArguments":"--username ${'$'}{auth_player_name} --gameDir ${'$'}{game_directory}",
                "libraries":[]}"""
        )
        val meta = VersionMeta.parse(legacy)
        assertEquals(listOf("--username", "\${auth_player_name}", "--gameDir", "\${game_directory}"), meta.arguments.resolveGame(emptySet()))
        assertNull(meta.arguments.resolveJvm(emptySet()))
    }
}

class LaunchPlannerTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun buildsRealCommandLineWithSubstitutions() {
        val paths = LauncherPaths(temp.newFolder("home").toPath()).createAll()
        val meta = VersionMeta.parse(parseJson(modernVersionJson()))
        val instance = Instance(name = "Test", versionId = "1.21.4", memoryMb = 6144, resolutionWidth = 1920, resolutionHeight = 1080)
        val store = InstanceStore(paths)
        val instancePaths = store.pathsFor("Test").createAll()
        val command = LaunchPlanner(paths).build(
            meta = meta,
            instance = instance,
            instancePaths = instancePaths,
            javaExecutable = Path.of("/bin/java"),
            account = Account("Steve", "0123456789abcdef", "secret-token", "msa", "12345")
        )

        val joined = command.command.joinToString(" ")
        assertTrue(joined.contains("-Xmx6144M"))
        assertTrue(joined.contains("-Djava.library.path=" + instancePaths.natives.toAbsolutePath()))
        assertTrue(joined.contains("--username Steve"))
        assertTrue(joined.contains("--accessToken secret-token"))
        assertTrue(joined.contains("--width 1920"))
        assertTrue(joined.contains("net.minecraft.client.main.Main"))
        assertEquals(instancePaths.gameDir, command.workingDirectory)
        assertTrue("token must be hidden in logs", !command.redacted().contains("secret-token"))
        assertTrue(command.redacted().contains("<redacted>"))
        // Libraries are missing in this synthetic home, so the planner must report that.
        assertTrue(command.warnings.any { it.contains("Missing library") || it.contains("Missing 1.21.4.jar") })
    }

    @Test
    fun appliesInstanceMemoryAndJvmArgs() {
        val paths = LauncherPaths(temp.newFolder("home2").toPath()).createAll()
        val meta = VersionMeta.parse(parseJson(modernVersionJson()))
        val instance = Instance(
            name = "Tuned",
            versionId = "1.21.4",
            memoryMb = 2048,
            jvmArgs = "-XX:+UseSerialGC -Xmx9999M"
        )
        val command = LaunchPlanner(paths).build(
            meta, instance, InstanceStore(paths).pathsFor("Tuned").createAll(), Path.of("/bin/java"), Account.offline
        )
        val joined = command.command.joinToString(" ")
        assertTrue(joined.contains("-Xmx2048M"))
        assertFalse("instance JVM args must not override the heap", joined.contains("-Xmx9999M"))
        assertTrue(joined.contains("-XX:+UseSerialGC"))
    }
}

class InstanceVersionTest {
    @Test
    fun derivesBaseVersionForMergedLoaderProfiles() {
        assertEquals("1.21.4", Instance(name = "a", versionId = "fabric-loader-0.20.1-1.21.4").baseVersion)
        assertEquals("26.3", Instance(name = "b", versionId = "fabric-loader-0.20.1-26.3", minecraftVersion = "26.3").baseVersion)
        assertEquals("1.8.9", Instance(name = "c", versionId = "1.8.9").baseVersion)
    }
}

class MergedProfileTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun mergedLoaderProfileRunsTheVanillaJar() {
        val paths = LauncherPaths(temp.newFolder("home3").toPath()).createAll()
        val merged = VersionMeta.parse(
            obj(
                "id" to str("fabric-loader-0.20.1-1.21.4"),
                "type" to str("release"),
                "mainClass" to str("net.fabricmc.loader.impl.launch.knot.KnotClient"),
                "inheritsFrom" to str("1.21.4"),
                "libraries" to arr(emptyList()),
                "arguments" to obj("game" to arr(emptyList()), "jvm" to arr(emptyList()))
            )
        )
        val instancePaths = InstanceStore(paths).pathsFor("Merged").createAll()
        Files.createDirectories(paths.versionDir("1.21.4"))
        Files.writeString(paths.versionJar("1.21.4"), "jar")

        val command = LaunchPlanner(paths).build(
            merged,
            Instance(name = "Merged", versionId = "fabric-loader-0.20.1-1.21.4", minecraftVersion = "1.21.4"),
            instancePaths,
            Path.of("/bin/java"),
            Account.offline
        )
        assertTrue(command.classpath.contains(paths.versionJar("1.21.4")))
        assertFalse(command.warnings.any { it.contains("run install") })
        assertEquals("net.fabricmc.loader.impl.launch.knot.KnotClient", command.command[command.command.indexOf(merged.mainClass)])
    }
}

class InstanceStoreTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun savesListsUpdatesAndDeletes() {
        val paths = LauncherPaths(temp.newFolder("home").toPath())
        val store = InstanceStore(paths)
        store.save(Instance(name = "Survival", versionId = "1.21.4"))
        store.save(Instance(name = "PvP", versionId = "1.8.9", loader = "fabric", loaderVersion = "0.16.9"))

        assertEquals(2, store.list().size)
        assertNotNull(store.find("PvP"))
        assertEquals("fabric", store.find("PvP")?.loader)
        assertTrue(Files.exists(store.pathsFor("PvP").configFile))
        assertTrue(Files.isDirectory(store.pathsFor("PvP").mods))

        store.update("PvP") { it.copy(memoryMb = 8192) }
        assertEquals(8192, store.find("PvP")?.memoryMb)

        assertTrue(store.delete("PvP"))
        assertNull(store.find("PvP"))
        assertFalse(Files.exists(store.pathsFor("PvP").root))
    }
}

class PerformanceTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun presetsAreDistinctAndMonotonic() {
        assertEquals(5, Presets.all.size)
        assertEquals(Presets.all.size, Presets.all.map { it.id }.toSet().size)
        assertTrue(Presets.potato.renderDistance < Presets.quality.renderDistance)
        assertTrue(Presets.potato.memoryMb < Presets.quality.memoryMb)
        assertNull(Presets.byId("nope"))
        assertEquals("high", Presets.byId("HIGH")?.id)
    }

    @Test
    fun optionsFilePreservesUnknownKeys() {
        val gameDir = temp.newFolder("game").toPath()
        Files.writeString(
            gameDir.resolve("options.txt"),
            "key_key.forward:87\nfov:0.5\nrenderDistance:32\nsoundCategory_master:0.4\n"
        )
        OptionsFile.write(gameDir, Presets.potato)
        val values = OptionsFile.parse(Files.readAllLines(gameDir.resolve("options.txt")))
        assertEquals("4", values["renderDistance"])
        assertEquals("87", values["key_key.forward"])
        assertEquals("0.5", values["fov"])
        assertEquals("0.4", values["soundCategory_master"])
        assertEquals("false", values["enableVsync"])
        assertEquals("60", values["maxFps"])
    }

    private class FakeModSource(
        private val supported: Map<String, ModVersion?>,
        val downloaded: MutableList<String> = ArrayList()
    ) : ModSource {
        override fun bestVersion(slug: String, loader: String, gameVersion: String): ModVersion? = supported[slug]
        override fun download(version: ModVersion, targetDir: Path, keepFilename: Boolean): Path {
            downloaded += version.name
            val file = targetDir.resolve("${version.name}.jar")
            Files.createDirectories(targetDir)
            Files.writeString(file, "jar")
            return file
        }
    }

    @Test
    fun optimizerInstallsOnlyCompatibleMods() {
        val version = ModVersion(
            id = "v1",
            projectId = "p",
            name = "1.2.3",
            versionNumber = "1.2.3",
            versionType = "release",
            loaders = listOf("fabric"),
            gameVersions = listOf("1.21.4"),
            files = listOf(com.nexlauncher.pc.mods.ModFile("sodium.jar", "https://example.invalid/s.jar", 10, "aa", true)),
            downloadUrl = "https://example.invalid/s.jar"
        )
        val source = FakeModSource(mapOf("sodium" to version, "lithium" to null))
        val catalog = listOf(
            OptimizationCandidate("sodium", "Sodium", "LGPL-3.0", "renderer"),
            OptimizationCandidate("lithium", "Lithium", "LGPL-3.0", "logic"),
            OptimizationCandidate("memoryleakfix", "MemoryLeakFix", "see Modrinth", "leaks", minimumMinor = 21)
        )
        val optimizer = Optimizer(source, catalog)
        val home = LauncherPaths(temp.newFolder("perf").toPath()).createAll()
        val store = InstanceStore(home)
        val instance = store.save(Instance(name = "Perf", versionId = "1.20.1", loader = "fabric"))
        val report = optimizer.apply(instance, store.pathsFor("Perf").createAll(), Presets.balanced, "fabric")

        assertEquals(1, report.installed.size)
        assertTrue(report.installed.first().startsWith("Sodium"))
        assertEquals(2, report.skipped.size)
        assertEquals(listOf("1.2.3"), source.downloaded)
        assertTrue(Files.exists(store.pathsFor("Perf").mods.resolve("1.2.3.jar")))
        assertTrue(Files.exists(store.pathsFor("Perf").gameDir.resolve("options.txt")))
    }
}

class SizeTest {
    @Test
    fun formatsBytes() {
        assertEquals("512 B", Sizes.human(512))
        assertEquals("1.0 KB", Sizes.human(1024))
        assertEquals("1.8 MB", Sizes.human(1_935_041))
    }
}

class ForgeVersionTest {
    @Test
    fun filtersTargetVersionAndSortsNumerically() {
        val xml = """
            <metadata><versioning><versions>
              <version>1.20.1-47.2.9</version>
              <version>1.20.1-47.2.10</version>
              <version>1.19.2-43.3.0</version>
              <version>1.20.1-47.1.0</version>
            </versions></versioning></metadata>
        """.trimIndent()
        val parsed = ForgeLoader(tempHome()).parseVersions(xml, "1.20.1")
        assertEquals(listOf("47.2.10", "47.2.9", "47.1.0"), parsed)
    }

    @Test
    fun buildsTheOfficialInstallerUrls() {
        val loader = ForgeLoader(tempHome())
        assertEquals(
            "https://maven.minecraftforge.net/net/minecraftforge/forge/1.20.1-47.2.0/forge-1.20.1-47.2.0-installer.jar",
            loader.installerUrl(ForgeLoader.Flavour.FORGE, "1.20.1", "47.2.0")
        )
        assertEquals(
            "https://maven.neoforged.net/releases/net/neoforged/neoforge/20.4.237/neoforge-20.4.237-installer.jar",
            loader.installerUrl(ForgeLoader.Flavour.NEOFORGE, "1.20.4", "20.4.237")
        )
    }

    private fun tempHome(): LauncherPaths = LauncherPaths(java.nio.file.Files.createTempDirectory("forge-test"))
}

class WardrobeTest {
    private val paths = LauncherPaths(java.nio.file.Files.createTempDirectory("wardrobe-test"))

    @Test
    fun installsRealTexturesAndEquipsOnlyOwnedItems() {
        val wardrobe = Wardrobe(paths)
        assertTrue(wardrobe.search(Wardrobe.Kind.CAPE).isNotEmpty())

        val result = wardrobe.install("cape-ember")
        assertTrue("texture must be written", result.file.exists())
        assertTrue(result.bytes > 0)
        val image = javax.imageio.ImageIO.read(result.file.toFile())
        assertEquals(64, image.width)
        assertEquals(32, image.height)

        val equipped = wardrobe.equip("cape-ember", "friends")
        assertEquals("cape-ember", equipped.equipped["cape"])
        assertEquals("friends", equipped.visibility["cape"])

        val error = runCatching { wardrobe.equip("cape-void") }.exceptionOrNull()
        assertTrue("equipping an unowned item must fail", error is IllegalStateException)
    }

    @Test
    fun searchesByKindAndQuery() {
        val wardrobe = Wardrobe(paths)
        assertEquals(5, wardrobe.search(Wardrobe.Kind.CAPE).size)
        assertTrue(wardrobe.search(query = "aurora").all { it.name.lowercase().contains("aurora") })
        assertEquals(1, wardrobe.search(Wardrobe.Kind.SKIN, "voyager").size)
    }

    @Test
    fun generatesSkinsInTheMinecraftLayout() {
        val wardrobe = Wardrobe(paths)
        val skin = wardrobe.install("skin-nex")
        val image = javax.imageio.ImageIO.read(skin.file.toFile())
        assertEquals(64, image.width)
        assertEquals(64, image.height)
        assertTrue("head area must be painted", image.getRGB(4, 4) != 0)
    }
}

class ModpackRoundTripTest {
    @Test
    fun exportsAndReimportsAnInstance() {
        val home = LauncherPaths(java.nio.file.Files.createTempDirectory("pack-test")).createAll()
        val instances = InstanceStore(home)
        val instance = instances.save(
            Instance(name = "Packed", versionId = "1.21.4", minecraftVersion = "1.21.4", loader = "fabric",
                loaderVersion = "0.16.9", createdAt = "2026-12-08T00:00:00Z")
        )
        val mods = instances.pathsFor(instance.name).mods
        Files.createDirectories(mods)
        Files.writeString(mods.resolve("sodium.jar"), "fake-jar-bytes")
        Files.createDirectories(instances.pathsFor(instance.name).gameDir.resolve("config"))
        Files.writeString(instances.pathsFor(instance.name).gameDir.resolve("config").resolve("sodium.properties"), "a=1")

        val service = ModpackService(home, Installer(home), instances)
        val out = home.home.resolve("Packed.mrpack")
        service.exportPack("Packed", out)
        assertTrue(Files.size(out) > 0)

        val manifest = service.readManifest(out)
        assertEquals("1.21.4", manifest.minecraft)
        assertEquals("0.16.9", manifest.fabricLoader)
        assertEquals(1, manifest.files.size)
        assertEquals("mods/sodium.jar", manifest.files.first().path)

        // Import needs the vanilla version present; a stub JSON stands in for it so no network is used.
        val versionDir = home.versionDir("1.21.4")
        Files.createDirectories(versionDir)
        Files.writeString(versionDir.resolve("1.21.4.json"), "{}")
        Files.writeString(versionDir.resolve("1.21.4.jar"), "jar")

        val result = service.importPack(out, "PackedCopy")
        assertEquals("PackedCopy", result.instance.name)
        // The mod is inside overrides/, so it lands in the new instance even without a download URL.
        assertTrue(instances.pathsFor("PackedCopy").mods.resolve("sodium.jar").exists())
        assertTrue(instances.pathsFor("PackedCopy").gameDir.resolve("config/sodium.properties").exists())
    }
}

class InstallerHubTest {
    @get:Rule
    val temp = TemporaryFolder()

    private fun hub(paths: LauncherPaths): ContentHub {
        val instances = InstanceStore(paths)
        return ContentHub(paths, instances, ModpackService(paths, Installer(paths), instances))
    }

    private fun worldZip(name: String, worldName: String): Path {
        val file = temp.newFile("$name.zip").toPath()
        java.util.zip.ZipOutputStream(Files.newOutputStream(file)).use { zip ->
            listOf("level.dat" to "level", "region/r.0.0.mca" to "region", "icon.png" to "png").forEach { (path, body) ->
                zip.putNextEntry(java.util.zip.ZipEntry("$worldName/$path"))
                zip.write(body.toByteArray())
                zip.closeEntry()
            }
        }
        return file
    }

    @Test
    fun importsWorldFromZipWithoutOverwriting() {
        val paths = LauncherPaths(temp.newFolder("home").toPath())
        val instances = InstanceStore(paths)
        instances.save(Instance(name = "Survival", versionId = "1.21.4"))
        val hub = hub(paths)

        val first = hub.importWorld("Survival", worldZip("one", "MyWorld"))
        assertEquals("MyWorld", first.name)
        assertTrue(Files.exists(first.path.resolve("level.dat")))
        assertTrue(Files.exists(first.path.resolve("region/r.0.0.mca")))

        val second = hub.importWorld("Survival", worldZip("two", "MyWorld"))
        assertEquals("MyWorld (2)", second.name)
        assertEquals(2, hub.worlds("Survival").size)
    }

    @Test
    fun exportsRenamesAndDeletesWorlds() {
        val paths = LauncherPaths(temp.newFolder("home2").toPath())
        val instances = InstanceStore(paths)
        instances.save(Instance(name = "Modded", versionId = "1.20.1"))
        val hub = hub(paths)
        hub.importWorld("Modded", worldZip("three", "Base"))

        val out = temp.newFolder("out").toPath().resolve("Base.zip")
        hub.exportWorld("Modded", "Base", out)
        assertTrue(Files.size(out) > 0)

        val renamed = hub.renameWorld("Modded", "Base", "Renamed World")
        assertEquals("Renamed World", renamed.name)
        assertTrue(hub.deleteWorld("Modded", "Renamed World"))
        assertTrue(hub.worlds("Modded").isEmpty())
    }

    @Test
    fun readsManifestAndFindsUntrackedFiles() {
        val paths = LauncherPaths(temp.newFolder("home3").toPath())
        val instances = InstanceStore(paths)
        instances.save(Instance(name = "Fabric", versionId = "1.20.1", loader = "fabric"))
        val hub = hub(paths)
        val gameDir = instances.pathsFor("Fabric").gameDir
        Files.createDirectories(gameDir.resolve("mods"))
        Files.writeString(gameDir.resolve("mods/sodium.jar"), "tracked")
        Files.writeString(gameDir.resolve("mods/manual.jar"), "manual")
        Files.writeString(
            gameDir.resolve(".nexlauncher-content.json"),
            """{"items":[{"projectId":"AANobbMI","slug":"sodium","title":"Sodium","kind":"mod","versionId":"abc","versionNumber":"0.5.11","path":"mods/sodium.jar","sha1":"deadbeef","installedAt":"2026-01-01T00:00:00Z"}]}"""
        )

        val installed = hub.installed("Fabric")
        assertEquals(1, installed.size)
        assertEquals("sodium", installed.first().slug)
        assertEquals(listOf("manual.jar"), hub.untrackedFiles("Fabric", ContentKind.MOD))

        assertEquals("Sodium", hub.remove("Fabric", "sodium"))
        assertFalse(Files.exists(gameDir.resolve("mods/sodium.jar")))
        assertTrue(hub.installed("Fabric").isEmpty())
    }

    @Test
    fun kindsAndFileNamesAreSafe() {
        assertEquals(ContentKind.MODPACK, ContentKind.parse("modpack"))
        assertEquals(ContentKind.RESOURCE_PACK, ContentKind.parse("resource-pack"))
        assertEquals(ContentKind.WORLD, ContentKind.parse("world"))
        assertNull(ContentKind.parse("nope"))
        assertNull(ContentKind.WORLD.modrinthType)
        assertEquals("mod", ContentKind.MOD.modrinthType)
        assertTrue(ContentKind.MOD.loaderAware)
        assertFalse(ContentKind.SHADER.loaderAware)
        assertEquals("a-b-c.jar", ContentHub.safeFileName("a/b\\c.jar"))
        assertEquals("content", ContentHub.safeFileName("   "))
        assertEquals("HUD-1.1.0.jar", ContentHub.safeFileName("HUD-1.1.0.jar"))
    }
}
