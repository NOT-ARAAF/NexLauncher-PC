package com.nexlauncher.pc.perf

import com.nexlauncher.pc.instances.Instance
import com.nexlauncher.pc.instances.InstancePaths
import com.nexlauncher.pc.mods.ModSource
import com.nexlauncher.pc.mods.Modrinth
import com.nexlauncher.pc.mods.ModVersion
import com.nexlauncher.pc.util.ensureDir
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.exists

/**
 * Performance presets. The values are the levers that actually move frame rate in
 * modern Minecraft (render distance, simulation distance, entity distance, shadows,
 * mipmaps, VSync) plus the two launcher-side levers: heap size and JVM flags.
 *
 * These are settings, not promises: no FPS numbers are claimed anywhere, because frame
 * rate depends on the machine, the resolution and the world.
 */
data class PerformancePreset(
    val id: String,
    val label: String,
    val summary: String,
    val memoryMb: Int,
    val renderDistance: Int,
    val simulationDistance: Int,
    val entityDistance: Double,
    val graphicsMode: Int,
    val particles: Int,
    val entityShadows: Boolean,
    val maxFps: Int,
    val vsync: Boolean,
    val mipmapLevels: Int,
    val jvmArgs: String
)

object Presets {
    val potato = PerformancePreset(
        id = "potato",
        label = "Potato PC",
        summary = "Integrated graphics and 4 GB of RAM. Chunks close in, everything cheap.",
        memoryMb = 1536,
        renderDistance = 4,
        simulationDistance = 4,
        entityDistance = 0.5,
        graphicsMode = 0,
        particles = 2,
        entityShadows = false,
        maxFps = 60,
        vsync = false,
        mipmapLevels = 0,
        jvmArgs = "-XX:+UseSerialGC -XX:TieredStopAtLevel=1"
    )

    val low = PerformancePreset(
        id = "low",
        label = "Low-end PC",
        summary = "Laptops and older desktops. Smooth frames over visual detail.",
        memoryMb = 2048,
        renderDistance = 6,
        simulationDistance = 5,
        entityDistance = 0.75,
        graphicsMode = 0,
        particles = 1,
        entityShadows = false,
        maxFps = 120,
        vsync = false,
        mipmapLevels = 1,
        jvmArgs = "-XX:+UseG1GC -XX:G1NewSizePercent=20 -XX:MaxGCPauseMillis=40"
    )

    val balanced = PerformancePreset(
        id = "balanced",
        label = "Balanced",
        summary = "The default: full visuals at a distance most machines can hold.",
        memoryMb = 4096,
        renderDistance = 10,
        simulationDistance = 8,
        entityDistance = 1.0,
        graphicsMode = 1,
        particles = 0,
        entityShadows = true,
        maxFps = 240,
        vsync = false,
        mipmapLevels = 4,
        jvmArgs = "-XX:+UseG1GC -XX:G1NewSizePercent=30 -XX:G1MaxNewSizePercent=40 -XX:MaxGCPauseMillis=25"
    )

    val high = PerformancePreset(
        id = "high",
        label = "High performance",
        summary = "Fast GPUs, high refresh monitors. Frame rate first, short viewing distance cost.",
        memoryMb = 6144,
        renderDistance = 12,
        simulationDistance = 10,
        entityDistance = 1.0,
        graphicsMode = 1,
        particles = 1,
        entityShadows = false,
        maxFps = 0,
        vsync = false,
        mipmapLevels = 4,
        jvmArgs = "-XX:+UseG1GC -XX:G1NewSizePercent=30 -XX:MaxGCPauseMillis=20 -XX:+AlwaysPreTouch"
    )

    val quality = PerformancePreset(
        id = "quality",
        label = "Maximum quality",
        summary = "Everything on: long draw distance, shadows, mipmaps, uncapped frames.",
        memoryMb = 8192,
        renderDistance = 16,
        simulationDistance = 12,
        entityDistance = 1.5,
        graphicsMode = 2,
        particles = 0,
        entityShadows = true,
        maxFps = 0,
        vsync = true,
        mipmapLevels = 4,
        jvmArgs = "-XX:+UseG1GC -XX:G1NewSizePercent=40 -XX:G1MaxNewSizePercent=50"
    )

    val all = listOf(potato, low, balanced, high, quality)

    fun byId(id: String): PerformancePreset? = all.firstOrNull { it.id.equals(id, ignoreCase = true) }
}

/**
 * A mod we recommend for performance. Compatibility is *not* assumed here: the slug is
 * resolved against Modrinth for the instance's exact Minecraft version and loader, and
 * anything without a published compatible build is skipped with a reason.
 */
data class OptimizationCandidate(
    val slug: String,
    val name: String,
    val license: String,
    val purpose: String,
    /** Minimum Minecraft version family this mod is useful for; null means any. */
    val minimumMinor: Int? = null
)

object PerformanceCatalog {
    val candidates = listOf(
        OptimizationCandidate("sodium", "Sodium", "LGPL-3.0", "Rewrites the chunk renderer: the single biggest frame-rate gain on modern versions."),
        OptimizationCandidate("lithium", "Lithium", "LGPL-3.0", "Optimises game logic, entity ticking and AI without changing behaviour."),
        OptimizationCandidate("ferrite-core", "FerriteCore", "MIT", "Cuts model and block-state memory use substantially."),
        OptimizationCandidate("immediatelyfast", "ImmediatelyFast", "See Modrinth", "Batches immediate-mode GUI, text and entity rendering."),
        OptimizationCandidate("entityculling", "EntityCulling", "See Modrinth", "Skips drawing entities hidden behind blocks."),
        OptimizationCandidate("modernfix", "ModernFix", "See Modrinth", "Faster startup, lower memory, fewer stutters."),
        OptimizationCandidate("c2me-fabric", "C2ME", "LGPL-3.0", "Multithreaded chunk generation and loading (Fabric-family loaders)."),
        OptimizationCandidate("krypton", "Krypton", "LGPL-3.0", "Optimises the network stack; helps on busy servers."),
        OptimizationCandidate("badoptimizations", "BadOptimizations", "See Modrinth", "Micro-optimisations across rendering and ticking."),
        OptimizationCandidate("memoryleakfix", "MemoryLeakFix", "See Modrinth", "Patches known memory leaks in the client and world code.", minimumMinor = 21)
    )
}

data class CandidateResolution(
    val candidate: OptimizationCandidate,
    val version: ModVersion?,
    val reason: String
) {
    val compatible: Boolean get() = version != null
}

data class OptimizationReport(
    val instance: String,
    val minecraftVersion: String,
    val loader: String,
    val preset: String,
    val installed: List<String>,
    val skipped: List<Pair<String, String>>,
    val modsDirectory: Path
)

/**
 * Installs the performance set into one instance. Every download goes to that instance's
 * own `mods/` folder, so two instances can run different mod versions — and removing an
 * instance can never break another one.
 */
class Optimizer(
    private val modrinth: ModSource = Modrinth(),
    private val catalog: List<OptimizationCandidate> = PerformanceCatalog.candidates
) {

    fun resolve(minecraftVersion: String, loader: String, candidates: List<OptimizationCandidate> = catalog): List<CandidateResolution> {
        val results = ArrayList<CandidateResolution>()
        for (candidate in candidates) {
            val minor = minecraftVersion.split('.').getOrNull(1)?.toIntOrNull()
            if (candidate.minimumMinor != null && (minor == null || minor < candidate.minimumMinor)) {
                results += CandidateResolution(candidate, null, "targets newer Minecraft versions")
                continue
            }
            val attempt = runCatching { modrinth.bestVersion(candidate.slug, loader, minecraftVersion) }
            if (attempt.isFailure) {
                results += CandidateResolution(candidate, null, "Modrinth lookup failed: ${attempt.exceptionOrNull()?.message}")
                continue
            }
            val version = attempt.getOrNull()
            results += if (version == null) {
                CandidateResolution(candidate, null, "no published build for $loader $minecraftVersion")
            } else {
                CandidateResolution(candidate, version, "version ${version.versionNumber}")
            }
        }
        return results
    }

    fun apply(
        instance: Instance,
        instancePaths: InstancePaths,
        preset: PerformancePreset,
        loader: String,
        download: Boolean = true,
        minecraftVersion: String = instance.baseVersion
    ): OptimizationReport {
        val modsDir = instancePaths.mods.ensureDir()
        val resolutions = resolve(minecraftVersion, loader)
        val installed = ArrayList<String>()
        val skipped = ArrayList<Pair<String, String>>()

        for (resolution in resolutions) {
            val version = resolution.version
            if (version == null) {
                skipped += resolution.candidate.name to resolution.reason
                continue
            }
            if (download) {
                runCatching { modrinth.download(version, modsDir) }
                    .onSuccess { installed += "${resolution.candidate.name} ${version.versionNumber}" }
                    .onFailure { error -> skipped += resolution.candidate.name to (error.message ?: "download failed") }
            } else {
                installed += "${resolution.candidate.name} ${version.versionNumber} (not downloaded)"
            }
        }

        OptionsFile.write(instancePaths.gameDir, preset)
        return OptimizationReport(
            instance = instance.name,
            minecraftVersion = minecraftVersion,
            loader = loader,
            preset = preset.id,
            installed = installed,
            skipped = skipped,
            modsDirectory = modsDir
        )
    }
}

/**
 * Merges performance values into `options.txt` while preserving every key this launcher
 * does not own (keybinds, resource packs, unknown future options). This is the same
 * approach the Android build uses, and it is why presets never wipe a player's setup.
 */
object OptionsFile {

    fun valuesFor(preset: PerformancePreset, existing: Map<String, String>): Map<String, String> {
        val guiScale = existing["guiScale"] ?: "0"
        val fov = existing["fov"] ?: "0.0"
        return linkedMapOf(
            "renderDistance" to preset.renderDistance.toString(),
            "simulationDistance" to preset.simulationDistance.toString(),
            "entityDistanceScaling" to preset.entityDistance.toString(),
            "graphicsMode" to preset.graphicsMode.toString(),
            "particles" to preset.particles.toString(),
            "entityShadows" to preset.entityShadows.toString(),
            "maxFps" to preset.maxFps.toString(),
            "enableVsync" to preset.vsync.toString(),
            "useVsync" to preset.vsync.toString(),
            "mipmapLevels" to preset.mipmapLevels.toString(),
            "guiScale" to guiScale,
            "fov" to fov
        )
    }

    fun write(gameDir: Path, preset: PerformancePreset) {
        gameDir.ensureDir()
        val file = gameDir.resolve("options.txt")
        val existing = if (file.exists()) parse(Files.readAllLines(file)) else LinkedHashMap()
        val merged = LinkedHashMap(existing)
        merged.putAll(valuesFor(preset, existing))
        val output = StringBuilder()
        for ((key, value) in merged) output.append(key).append(':').append(value).append('\n')
        Files.writeString(file, output.toString())
    }

    fun parse(lines: List<String>): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        for (line in lines) {
            if (line.isBlank() || line.startsWith("#")) continue
            val index = line.indexOf(':')
            if (index <= 0) continue
            result[line.substring(0, index)] = line.substring(index + 1)
        }
        return result
    }
}
