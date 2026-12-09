package com.nexlauncher.pc.mc

import com.nexlauncher.pc.util.LauncherPaths
import com.nexlauncher.pc.util.Platform
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.io.path.exists
import kotlin.io.path.isDirectory

data class JavaRuntime(
    val executable: Path,
    val version: String,
    val major: Int,
    val arch: String,
    val vmVendor: String
) {
    val is64Bit: Boolean get() = arch.contains("64")
    override fun toString(): String =
        "$version ($vmVendor, $arch) — $executable"
}

/**
 * Finds usable JVMs. Windows does not put a reliable `java` on PATH, so the standard
 * install locations, JAVA_HOME and the launcher's own managed runtimes are all probed.
 * Every candidate is actually executed, because a broken Java install is worse than none.
 */
object JavaFinder {

    fun candidates(paths: LauncherPaths): List<Path> {
        val result = LinkedHashSet<Path>()
        val executableName = Platform.jvmExecutable

        System.getenv("JAVA_HOME")?.takeIf { it.isNotBlank() }?.let { home ->
            val path = Path.of(home, "bin", executableName)
            if (path.exists()) result.add(path)
        }

        System.getenv("PATH")?.split(java.io.File.pathSeparatorChar)?.forEach { entry ->
            if (entry.isBlank()) return@forEach
            for (name in listOf("java", "java.exe", "javaw.exe")) {
                val candidate = Path.of(entry, name)
                if (candidate.exists()) result.add(candidate)
            }
        }

        paths.runtimes.takeIf { it.isDirectory() }?.let { runtimeRoot ->
            Files.list(runtimeRoot).use { stream ->
                stream.forEach { runtime ->
                    for (relative in listOf("bin/java", "bin/java.exe", "bin/javaw.exe", "Contents/Home/bin/java")) {
                        val candidate = runtime.resolve(relative)
                        if (candidate.exists()) result.add(candidate)
                    }
                }
            }
        }

        if (Platform.isWindows) {
            val roots = listOfNotNull(
                System.getenv("ProgramFiles"),
                System.getenv("ProgramFiles(x86)"),
                System.getenv("LOCALAPPDATA")
            ).map { Path.of(it) }
            val vendors = listOf(
                "Java", "Eclipse Adoptium", "Eclipse Foundation", "Microsoft", "Zulu",
                "BellSoft", "Amazon Corretto", "Semeru", "JetBrains"
            )
            for (root in roots) {
                for (vendor in vendors) {
                    val vendorDir = root.resolve(vendor)
                    if (!vendorDir.isDirectory()) continue
                    Files.list(vendorDir).use { stream ->
                        stream.forEach { jdk ->
                            for (relative in listOf("bin/javaw.exe", "bin/java.exe")) {
                                val candidate = jdk.resolve(relative)
                                if (candidate.exists()) result.add(candidate)
                            }
                        }
                    }
                }
            }
        }

        return result.toList()
    }

    fun probe(executable: Path): JavaRuntime? {
        return try {
            val process = ProcessBuilder(executable.toString(), "-version")
                .redirectErrorStream(true)
                .start()
            val output = process.inputStream.bufferedReader().readText()
            process.waitFor(20, TimeUnit.SECONDS)
            if (process.exitValue() != 0) return null

            val versionMatch = Regex("version \"([^\"]+)\"").find(output) ?: return null
            val rawVersion = versionMatch.groupValues[1]
            val major = when {
                rawVersion.startsWith("1.") -> rawVersion.removePrefix("1.").substringBefore('.').toIntOrNull() ?: 0
                else -> rawVersion.substringBefore('.').toIntOrNull() ?: 0
            }
            val arch = when {
                output.contains("64-Bit") -> "x86_64"
                output.contains("Client VM", ignoreCase = true) -> "x86"
                else -> Platform.osArch
            }
            val vendor = when {
                output.contains("Eclipse Adoptium") -> "Eclipse Adoptium"
                output.contains("Microsoft") -> "Microsoft OpenJDK"
                output.contains("Zulu") -> "Azul Zulu"
                output.contains("OpenJDK") -> "OpenJDK"
                output.contains("HotSpot") -> "HotSpot"
                else -> "Java"
            }
            JavaRuntime(executable, rawVersion, major, arch, vendor)
        } catch (error: Exception) {
            null
        }
    }

    fun detect(paths: LauncherPaths): List<JavaRuntime> =
        candidates(paths).mapNotNull { probe(it) }.distinctBy { it.executable.toString() }

    /** Prefers a 64-bit runtime that satisfies [requiredMajor], then the newest one. */
    fun pick(runtimes: List<JavaRuntime>, requiredMajor: Int?): JavaRuntime? {
        if (runtimes.isEmpty()) return null
        val compliant = requiredMajor?.let { required -> runtimes.filter { it.major >= required } } ?: runtimes
        val pool = compliant.ifEmpty { runtimes }
        return pool.sortedWith(compareByDescending<JavaRuntime> { it.is64Bit }.thenByDescending { it.major }).firstOrNull()
    }
}
