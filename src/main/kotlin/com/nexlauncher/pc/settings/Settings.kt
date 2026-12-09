package com.nexlauncher.pc.settings

import com.nexlauncher.pc.util.Json
import com.nexlauncher.pc.util.LauncherPaths
import com.nexlauncher.pc.util.bool
import com.nexlauncher.pc.util.num
import com.nexlauncher.pc.util.obj
import com.nexlauncher.pc.util.parseJson
import com.nexlauncher.pc.util.str
import java.nio.file.Files
import kotlin.io.path.exists

/**
 * Launcher preferences (not game options). Minecraft's own video, audio and control
 * settings stay inside Minecraft — this file only holds launcher behaviour: default
 * memory, Java, language, theme, concurrency, notifications and update checks.
 */
data class LauncherSettings(
    val defaultMemoryMb: Int = 4096,
    val javaPath: String? = null,
    val downloadConcurrency: Int = 4,
    val language: String = "en_us",
    val theme: String = "ink",
    val checkForUpdates: Boolean = true,
    val notifications: Boolean = true,
    val backgroundDownloads: Boolean = true,
    val keepLauncherOpen: Boolean = true
) {
    fun toJson(): Json = obj(
        "defaultMemoryMb" to num(defaultMemoryMb),
        "javaPath" to str(javaPath),
        "downloadConcurrency" to num(downloadConcurrency),
        "language" to str(language),
        "theme" to str(theme),
        "checkForUpdates" to bool(checkForUpdates),
        "notifications" to bool(notifications),
        "backgroundDownloads" to bool(backgroundDownloads),
        "keepLauncherOpen" to bool(keepLauncherOpen)
    )

    companion object {
        fun fromJson(json: Json) = LauncherSettings(
            defaultMemoryMb = json.int("defaultMemoryMb", 4096),
            javaPath = json.string("javaPath").ifBlank { null },
            downloadConcurrency = json.int("downloadConcurrency", 4),
            language = json.string("language", "en_us"),
            theme = json.string("theme", "ink"),
            checkForUpdates = json.bool("checkForUpdates", true),
            notifications = json.bool("notifications", true),
            backgroundDownloads = json.bool("backgroundDownloads", true),
            keepLauncherOpen = json.bool("keepLauncherOpen", true)
        )
    }
}

class SettingsStore(private val paths: LauncherPaths) {

    fun load(): LauncherSettings {
        val file = paths.configFile
        if (!file.exists()) return LauncherSettings()
        return runCatching { LauncherSettings.fromJson(parseJson(Files.readString(file))) }
            .getOrElse { LauncherSettings() }
    }

    fun save(settings: LauncherSettings): LauncherSettings {
        paths.createAll()
        Files.writeString(paths.configFile, settings.toJson().encode())
        return settings
    }

    /** CLI-friendly setter: `memory=8192`, `theme=midnight`, `notifications=false`. */
    fun set(key: String, value: String): LauncherSettings {
        val current = load()
        val updated = when (key.lowercase()) {
            "memory", "defaultmemory", "defaultmemorymb" -> current.copy(defaultMemoryMb = value.toIntOrNull() ?: current.defaultMemoryMb)
            "java", "javapath" -> current.copy(javaPath = value.ifBlank { null })
            "concurrency", "downloads" -> current.copy(downloadConcurrency = value.toIntOrNull()?.coerceIn(1, 16) ?: current.downloadConcurrency)
            "language", "lang" -> current.copy(language = value)
            "theme" -> current.copy(theme = value)
            "updates", "checkforupdates" -> current.copy(checkForUpdates = value.toBooleanStrictOrNull() ?: current.checkForUpdates)
            "notifications" -> current.copy(notifications = value.toBooleanStrictOrNull() ?: current.notifications)
            "backgrounddownloads" -> current.copy(backgroundDownloads = value.toBooleanStrictOrNull() ?: current.backgroundDownloads)
            "keeplauncheropen" -> current.copy(keepLauncherOpen = value.toBooleanStrictOrNull() ?: current.keepLauncherOpen)
            else -> throw IllegalArgumentException("Unknown setting '$key'")
        }
        return save(updated)
    }
}
