package com.nexlauncher.pc.ui

import com.nexlauncher.pc.settings.LauncherSettings
import com.nexlauncher.pc.util.Sizes
import com.nexlauncher.pc.util.VersionInfo
import java.awt.BorderLayout
import java.awt.Dimension
import java.awt.GridLayout
import javax.swing.JCheckBox
import javax.swing.JPanel
import javax.swing.border.EmptyBorder
import kotlin.io.path.fileSize
import kotlin.io.path.exists

/** Launcher preferences and the folders this install uses. */
class SettingsPanel(app: LauncherState) : Screen(app) {

    private val memory = NumberStepper(4096, 512, 32768, 512)
    private val concurrency = NumberStepper(4, 1, 16, 1)
    private val javaCombo = compact(combo(listOf("Automatic")), 360)
    private val keepOpen = JCheckBox("Keep the launcher open when the game starts")
    private val updates = JCheckBox("Check for launcher updates")
    private val notifications = JCheckBox("Show notifications for finished downloads")
    private val saveButton = NexButton("Save settings", primary = true) { save() }
    private val status = caption("")
    private val paths = caption("Loading…").apply { font = font(11) }

    init {
        background = Palette.background
        border = EmptyBorder(24, 28, 24, 28)

        val header = vertical(heading("Settings"), caption("Launcher preferences only. Minecraft's own video and control settings stay in the game."))

        listOf(keepOpen, updates, notifications).forEach {
            it.isOpaque = false
            it.foreground = Palette.text
            it.font = font(13)
            it.alignmentX = LEFT_ALIGNMENT
        }

        val general = Card(16, Palette.surfaceHigh, Palette.border, 20).apply {
            add(subheading("General", 15))
            add(spacer(12))
            add(caption("Default memory for new instances (MB)"))
            add(spacer(4))
            add(memory)
            add(spacer(12))
            add(caption("Java runtime"))
            add(spacer(4))
            add(javaCombo)
            add(spacer(12))
            add(caption("Parallel downloads (1–16)"))
            add(spacer(4))
            add(concurrency)
            add(spacer(14))
            add(keepOpen)
            add(spacer(6))
            add(updates)
            add(spacer(6))
            add(notifications)
            add(spacer(16))
            add(saveButton)
            add(spacer(8))
            status.alignmentX = LEFT_ALIGNMENT
            add(status)
        }

        val folders = Card(16, Palette.surface, Palette.border, 20).apply {
            add(subheading("Folders", 15))
            add(spacer(10))
            paths.alignmentX = LEFT_ALIGNMENT
            add(paths)
            add(spacer(14))
            add(horizontal(
                NexButton("Open launcher folder") { app.openFolder(app.paths.home) },
                NexButton("Open logs") { app.openFolder(app.paths.logs) }
            ))
            add(spacer(16))
            add(subheading("About", 15))
            add(spacer(8))
            add(caption("${VersionInfo.launcherName} ${VersionInfo.version} · engine and window in one"))
            add(caption("Minecraft is a trademark of Mojang Studios. This launcher is unofficial."))
            add(spacer(8))
            add(caption("Account tokens stay in accounts.json on this PC."))
        }

        val body = JPanel(GridLayout(1, 2, 16, 0)).apply {
            isOpaque = false
            add(general)
            add(folders)
        }

        add(header, BorderLayout.NORTH)
        add(body, BorderLayout.CENTER)

        app.onChange { refresh() }
    }

    override fun refresh() {
        val settings = app.settings()
        memory.amount = settings.defaultMemoryMb
        concurrency.amount = settings.downloadConcurrency
        keepOpen.isSelected = settings.keepLauncherOpen
        updates.isSelected = settings.checkForUpdates
        notifications.isSelected = settings.notifications

        val runtimes = app.javaRuntimes()
        val items = listOf("Automatic") + runtimes.map { "Java ${it.major} — ${it.executable}" }
        val previous = javaCombo.selectedItem
        javaCombo.removeAllItems()
        items.forEach { javaCombo.addItem(it) }
        javaCombo.selectedItem = beforeOrFirst(items, settings.javaPath, previous)

        paths.text = "Home: ${app.paths.home} · ${folderSize(app.paths.home)} used"
    }

    private fun beforeOrFirst(items: List<String>, javaPath: String?, previous: Any?): String {
        if (javaPath != null) {
            val match = items.firstOrNull { it.endsWith(javaPath) }
            if (match != null) return match
        }
        return previous as? String ?: items.first()
    }

    private fun folderSize(path: java.nio.file.Path): String = runCatching {
        if (!path.exists()) return "0 B"
        var total = 0L
        java.nio.file.Files.walk(path).use { stream ->
            stream.filter { java.nio.file.Files.isRegularFile(it) }.forEach { total += runCatching { it.fileSize() }.getOrDefault(0L) }
        }
        Sizes.human(total)
    }.getOrElse { "unknown" }

    private fun save() {
        val javaChoice = javaCombo.selectedItem as? String
        val javaPath = if (javaChoice == null || javaChoice == "Automatic") null else javaChoice.substringAfter("— ").trim()
        val updated = LauncherSettings(
            defaultMemoryMb = memory.amount,
            javaPath = javaPath,
            downloadConcurrency = concurrency.amount,
            language = app.settings().language,
            theme = app.settings().theme,
            checkForUpdates = updates.isSelected,
            notifications = notifications.isSelected,
            backgroundDownloads = app.settings().backgroundDownloads,
            keepLauncherOpen = keepOpen.isSelected
        )
        background(
            work = { app.settingsStore.save(updated) },
            done = { result ->
                status.foreground = if (result.isSuccess) Palette.accent else Palette.danger
                status.text = result.fold({ "Settings saved." }, { "Could not save: ${it.message}" })
                app.fireChanged()
            }
        )
    }
}
