package com.nexlauncher.pc.mc

import com.nexlauncher.pc.util.LauncherPaths
import com.nexlauncher.pc.util.ensureDir
import java.nio.file.Files
import java.nio.file.Path
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Collections
import kotlin.io.path.exists

data class LaunchResult(
    val exitCode: Int,
    val seconds: Double,
    val logFile: Path,
    val crashLines: List<String>,
    val crashReport: Path?
) {
    val crashed: Boolean get() = exitCode != 0 || crashReport != null
}

/**
 * Runs the game process, mirrors its output into a per-launch log file and detects
 * crash reports. Keeping this separate from the planner means `--dry-run` and a real
 * launch share the exact same command construction.
 */
class GameLauncher(private val paths: LauncherPaths) {

    fun launch(
        instanceName: String,
        command: LaunchCommand,
        follow: Boolean = true,
        onLine: ((String) -> Unit)? = null
    ): LaunchResult {
        paths.logs.ensureDir()
        val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
        val logFile = paths.logs.resolve("$instanceName-$stamp.log")
        val processBuilder = ProcessBuilder(command.command)
            .directory(command.workingDirectory.toFile())
            .redirectErrorStream(true)

        if (com.nexlauncher.pc.util.Platform.isWindows) {
            // A dedicated console would flash a window; the log file is the console.
            processBuilder.redirectInput(ProcessBuilder.Redirect.PIPE)
        }

        val started = System.nanoTime()
        val process = processBuilder.start()
        val crashMarkers = Collections.synchronizedList(ArrayList<String>())
        val tail = Collections.synchronizedList(ArrayList<String>())
        val crashReport = findLatestCrashReport(command.workingDirectory)

        Files.newBufferedWriter(logFile).use { writer ->
            process.inputStream.bufferedReader().use { reader ->
                while (true) {
                    val line = reader.readLine() ?: break
                    writer.write(line)
                    writer.newLine()
                    writer.flush()
                    synchronized(tail) {
                        tail += line
                        if (tail.size > 400) tail.removeAt(0)
                    }
                    if (line.contains("Minecraft Crash Report", ignoreCase = true) ||
                        line.contains("A fatal error has been detected", ignoreCase = true) ||
                        line.startsWith("Exception in thread")
                    ) {
                        crashMarkers += line
                    }
                    if (follow) onLine?.invoke(line)
                }
            }
        }
        val exitCode = process.waitFor()
        val seconds = (System.nanoTime() - started) / 1_000_000_000.0

        val report = crashReport ?: findLatestCrashReport(command.workingDirectory)
        val crashLines = if (crashMarkers.isNotEmpty()) crashMarkers.toList() else {
            synchronized(tail) { tail.filter { it.contains("Caused by") || it.contains("java.lang.") }.takeLast(8) }
        }
        return LaunchResult(exitCode, seconds, logFile, crashLines, report)
    }

    /** Newest `crash-reports/crash-*.txt` in the instance, if any was written recently. */
    fun findLatestCrashReport(gameDir: Path): Path? {
        val dir = gameDir.resolve("crash-reports")
        if (!dir.exists()) return null
        return Files.list(dir).use { stream ->
            stream.filter { it.fileName.toString().endsWith(".txt") }
                .max(Comparator.comparingLong { it.toFile().lastModified() })
                .orElse(null)
        }
    }
}
