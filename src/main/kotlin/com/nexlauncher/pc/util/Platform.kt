package com.nexlauncher.pc.util

import java.io.File
import java.nio.file.Path
import java.security.MessageDigest
import kotlin.io.path.createDirectories
import kotlin.io.path.exists

/** OS/arch facts used by Mojang's rule engine and by the native-library extractor. */
object Platform {
    val osName: String = when {
        System.getProperty("os.name").lowercase().contains("win") -> "windows"
        System.getProperty("os.name").lowercase().contains("mac") -> "osx"
        else -> "linux"
    }

    val osVersion: String = System.getProperty("os.version") ?: ""

    /** Mojang's arch names: x86, x86_64, arm64. */
    val osArch: String = when (val arch = (System.getProperty("os.arch") ?: "").lowercase()) {
        "aarch64", "arm64" -> "arm64"
        "x86_64", "amd64" -> "x86_64"
        "x86", "i386", "i686" -> "x86"
        "arm" -> "arm32"
        else -> arch
    }

    val isWindows: Boolean get() = osName == "windows"
    val pathSeparator: String get() = File.pathSeparator
    val jvmExecutable: String get() = if (isWindows) "javaw.exe" else "java"
    val home = Path.of(System.getProperty("user.home"))
}

object Hashing {
    fun sha1(path: Path): String? = digest(path, "SHA-1")
    fun sha256(path: Path): String? = digest(path, "SHA-256")

    private fun digest(path: Path, algorithm: String): String? {
        if (!path.exists()) return null
        return try {
            val md = MessageDigest.getInstance(algorithm)
            path.toFile().inputStream().use { input ->
                val buffer = ByteArray(1 shl 16)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    md.update(buffer, 0, read)
                }
            }
            md.digest().joinToString("") { "%02x".format(it) }
        } catch (error: Exception) {
            null
        }
    }
}

object Sizes {
    fun human(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val units = arrayOf("KB", "MB", "GB", "TB")
        var value = bytes.toDouble() / 1024
        var unit = 0
        while (value >= 1024 && unit < units.size - 1) {
            value /= 1024
            unit++
        }
        return if (value >= 100) "${value.toInt()} ${units[unit]}" else String.format("%.1f %s", value, units[unit])
    }

    /** Short download count: 1.2M, 34.5K. */
    fun count(value: Long): String = when {
        value >= 1_000_000_000 -> String.format("%.1fB", value / 1_000_000_000.0)
        value >= 1_000_000 -> String.format("%.1fM", value / 1_000_000.0)
        value >= 1_000 -> String.format("%.1fK", value / 1_000.0)
        else -> value.toString()
    }
}

/**
 * Mojang library coordinates: `group:artifact:version[:classifier][@extension]`.
 * Parsed here once because the installer, the classpath builder and the natives
 * extractor all need the on-disk path and the file name.
 */
data class LibraryName(
    val group: String,
    val artifact: String,
    val version: String,
    val classifier: String? = null,
    val extension: String = "jar"
) {
    val groupPath: String get() = group.replace('.', '/')
    val fileName: String
        get() = buildString {
            append(artifact).append('-').append(version)
            if (!classifier.isNullOrEmpty()) append('-').append(classifier)
            append('.').append(extension)
        }

    val relativePath: String get() = "$groupPath/$artifact/$version/$fileName"

    companion object {
        /** Returns null for coordinates this launcher cannot interpret (e.g. `net.java:jinput-platform:2.0.5:natives-windows` is fine, but empty strings are not). */
        fun parse(coordinates: String): LibraryName? {
            if (coordinates.isBlank()) return null
            var body = coordinates.trim()
            var extension = "jar"
            val at = body.indexOf('@')
            if (at > 0) {
                extension = body.substring(at + 1)
                body = body.substring(0, at)
            }
            val parts = body.split(':')
            if (parts.size < 3) return null
            return LibraryName(
                group = parts[0],
                artifact = parts[1],
                version = parts[2],
                classifier = parts.getOrNull(3)?.takeIf { it.isNotEmpty() && it != "jar" },
                extension = extension
            )
        }
    }
}

fun Path.ensureDir(): Path = also { it.createDirectories() }

fun String.trimSlash(): String = trimEnd('/', '\\')
