package com.nexlauncher.pc.ui

import com.nexlauncher.pc.instances.Instance
import com.nexlauncher.pc.perf.Presets
import java.awt.BorderLayout
import java.awt.Component
import java.awt.Dimension
import java.awt.Font
import java.awt.GridLayout
import javax.swing.Box
import javax.swing.BoxLayout
import javax.swing.JComboBox
import javax.swing.JComponent
import javax.swing.JLabel
import javax.swing.JOptionPane
import javax.swing.JPanel
import javax.swing.border.EmptyBorder

/**
 * Play screen: one card per installed version on the left, the settings of the selected
 * version on the right. Every control writes through to the engine; nothing is a picture
 * of a setting.
 */
class PlayPanel(app: LauncherState, private val openScreen: (String) -> Unit) : Screen(app) {

    private val list = JPanel().apply {
        isOpaque = false
        layout = BoxLayout(this, BoxLayout.Y_AXIS)
    }
    private val selectedLabel = JLabel("Nothing selected").apply {
        font = font(19, Font.BOLD)
        foreground = Palette.text
    }
    private val selectedMeta = caption("")
    private val memory = NumberStepper(4096, 512, 32768, 512)
    private val widthStepper = NumberStepper(854, 320, 3840, 10)
    private val heightStepper = NumberStepper(480, 240, 2160, 10)
    private val jvmArgs = textField("Extra JVM arguments")
    private val javaCombo: JComboBox<String> = combo(listOf("Automatic"))
    private val presetCombo: JComboBox<String> = combo(Presets.all.map { it.label }, Presets.all.firstOrNull()?.label)
    private val status = caption("Pick a version on the left.")
    private val progress = progressBar().apply { isVisible = false }

    init {
        background = Palette.background
        border = EmptyBorder(18, 26, 18, 26)

        val header = JPanel(BorderLayout()).apply {
            isOpaque = false
            add(
                JPanel().apply {
                    isOpaque = false
                    layout = BoxLayout(this, BoxLayout.Y_AXIS)
                    add(heading("Play", 24))
                    add(caption("Choose a version, set its memory, then launch it."))
                },
                BorderLayout.WEST
            )
            add(
                horizontal(
                    NexButton("New version", primary = true) { openScreen("versions") },
                    NexButton("Downloads") { openScreen("downloads") }
                ),
                BorderLayout.EAST
            )
            border = EmptyBorder(0, 0, 14, 0)
        }

        val listCard = Card(16, Palette.surface, Palette.border, 14).apply {
            add(horizontal(subheading("Installed versions", 14), glue(), caption("Click a card to select")))
            add(spacer(10))
            val scroll = scroll(list, verticalAlways = true)
            scroll.maximumSize = Dimension(Int.MAX_VALUE, 460)
            scroll.alignmentX = Component.LEFT_ALIGNMENT
            add(scroll)
        }

        val settingsCard = Card(16, Palette.surfaceHigh, Palette.border, 18).apply {
            add(caption("SELECTED VERSION"))
            add(spacer(6))
            selectedLabel.alignmentX = Component.LEFT_ALIGNMENT
            add(selectedLabel)
            selectedMeta.alignmentX = Component.LEFT_ALIGNMENT
            add(selectedMeta)
            add(spacer(16))

            add(caption("ALLOCATED MEMORY"))
            memory.alignmentX = Component.LEFT_ALIGNMENT
            add(memory)
            add(spacer(12))

            add(caption("GAME RESOLUTION"))
            add(horizontal(caption("Width", Palette.muted, 11), widthStepper))
            add(spacer(4))
            add(horizontal(caption("Height", Palette.muted, 11), heightStepper))
            add(spacer(12))

            add(caption("JAVA RUNTIME"))
            javaCombo.maximumSize = Dimension(Int.MAX_VALUE, 32)
            javaCombo.alignmentX = Component.LEFT_ALIGNMENT
            add(javaCombo)
            add(spacer(12))

            add(caption("JVM ARGUMENTS"))
            jvmArgs.maximumSize = Dimension(Int.MAX_VALUE, 32)
            jvmArgs.alignmentX = Component.LEFT_ALIGNMENT
            add(jvmArgs)
            add(spacer(12))

            add(caption("PERFORMANCE PRESET"))
            presetCombo.maximumSize = Dimension(Int.MAX_VALUE, 32)
            presetCombo.alignmentX = Component.LEFT_ALIGNMENT
            add(presetCombo)
            add(spacer(14))

            add(
                horizontal(
                    NexButton("Save", primary = true) { save() },
                    NexButton("Apply preset") { applyPreset() },
                    NexButton("Repair") { repair() }
                )
            )
            add(spacer(8))
            add(horizontal(NexButton("Open game folder") { openFolder() }, NexButton("Logs") { openScreen("logs") }))
            add(spacer(12))
            status.alignmentX = Component.LEFT_ALIGNMENT
            add(status)
            add(spacer(6))
            progress.alignmentX = Component.LEFT_ALIGNMENT
            add(progress)
            add(Box.createVerticalGlue() as JComponent)
        }

        val body = JPanel(GridLayout(1, 2, 14, 0)).apply {
            isOpaque = false
            add(listCard)
            add(settingsCard)
        }

        add(header, BorderLayout.NORTH)
        add(body, BorderLayout.CENTER)

        app.onChange { refresh() }
    }

    override fun refresh() {
        val all = app.instanceList()
        val current = app.currentInstance()
        list.removeAll()
        if (all.isEmpty()) {
            list.add(
                JPanel(BorderLayout()).apply {
                    isOpaque = false
                    border = EmptyBorder(14, 4, 14, 4)
                    add(caption("No version installed yet. Use New version to download one."), BorderLayout.WEST)
                }
            )
        }
        all.forEach { instance ->
            list.add(instanceRow(instance, instance.name == current?.name))
            list.add(Box.createVerticalStrut(8))
        }
        list.revalidate()
        list.repaint()

        if (current == null) {
            selectedLabel.text = "Nothing selected"
            selectedMeta.text = ""
            return
        }
        selectedLabel.text = "Minecraft ${current.baseVersion}"
        selectedMeta.text = buildString {
            append(current.name)
            current.loader?.let { append(" · ${it.replaceFirstChar { c -> c.uppercase() }} ${current.loaderVersion ?: ""}".trimEnd()) }
        }
        memory.amount = current.memoryMb
        if (current.resolutionWidth > 0) widthStepper.amount = current.resolutionWidth
        if (current.resolutionHeight > 0) heightStepper.amount = current.resolutionHeight
        jvmArgs.text = current.jvmArgs

        val runtimes = app.javaRuntimes()
        val items = listOf("Automatic") + runtimes.map { "Java ${it.major} — ${it.executable}" }
        val previous = javaCombo.selectedItem
        val wanted = current.javaPath
        val existing = (0 until javaCombo.itemCount).map { javaCombo.getItemAt(it) }
        if (existing != items) {
            javaCombo.removeAllItems()
            items.forEach { javaCombo.addItem(it) }
        }
        javaCombo.selectedItem = when {
            wanted != null -> items.firstOrNull { it.endsWith(wanted) } ?: "Automatic"
            else -> previous as? String ?: "Automatic"
        }
    }

    private fun instanceRow(instance: Instance, selected: Boolean): JComponent = Card(
        12,
        if (selected) Palette.accentSoft else Palette.surfaceHigh,
        if (selected) Palette.accent else Palette.border,
        12
    ).apply {
        maximumSize = Dimension(Int.MAX_VALUE, 88)
        alignmentX = Component.LEFT_ALIGNMENT
        cursor = java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR)
        addMouseListener(object : java.awt.event.MouseAdapter() {
            override fun mouseClicked(e: java.awt.event.MouseEvent) = app.select(instance.name)
        })
        add(
            JPanel(BorderLayout()).apply {
                isOpaque = false
                add(
                    JPanel().apply {
                        isOpaque = false
                        layout = BoxLayout(this, BoxLayout.Y_AXIS)
                        add(
                            JLabel("Minecraft ${instance.baseVersion}").apply {
                                font = font(15, Font.BOLD)
                                foreground = Palette.text
                            }
                        )
                        add(caption("${instance.name} · ${instance.memoryMb} MB" + (instance.loader?.let { " · ${it.replaceFirstChar { c -> c.uppercase() }}" } ?: ""), Palette.muted, 11))
                    },
                    BorderLayout.WEST
                )
                add(
                    horizontal(
                        NexButton("Play", primary = true, compact = true) {
                            app.select(instance.name)
                            launch(instance)
                        },
                        NexButton("Folder", compact = true) { app.openFolder(app.instances.pathsFor(instance.name).root) },
                        NexButton("Delete", danger = true, compact = true) { delete(instance) }
                    ),
                    BorderLayout.EAST
                )
            }
        )
    }

    private fun save() {
        val instance = app.currentInstance() ?: return
        val javaChoice = javaCombo.selectedItem as? String
        val javaPath = if (javaChoice == null || javaChoice == "Automatic") null else javaChoice.substringAfter("— ").trim()
        val updated = instance.copy(
            memoryMb = memory.amount,
            jvmArgs = jvmArgs.text,
            javaPath = javaPath,
            resolutionWidth = widthStepper.amount,
            resolutionHeight = heightStepper.amount
        )
        background(
            work = { app.updateInstance(updated) },
            done = { result ->
                status.foreground = if (result.isSuccess) Palette.accent else Palette.danger
                status.text = result.fold({ "Saved ${it.name}." }, { "Could not save: ${it.message}" })
            }
        )
    }

    private fun applyPreset() {
        val instance = app.currentInstance() ?: return
        val preset = Presets.all.firstOrNull { it.label == presetCombo.selectedItem } ?: return
        memory.amount = preset.memoryMb
        jvmArgs.text = preset.jvmArgs
        val updated = instance.copy(memoryMb = preset.memoryMb, jvmArgs = preset.jvmArgs)
        background(
            work = { app.optimize(updated, preset.id) { stage -> javax.swing.SwingUtilities.invokeLater { status.text = stage } } },
            done = { result ->
                result.onSuccess { report ->
                    status.foreground = Palette.accent
                    status.text = "${preset.label} applied · ${report.installed.size} mod(s) installed" +
                        if (report.skipped.isEmpty()) "" else ", ${report.skipped.size} skipped"
                    refresh()
                }
                result.onFailure { error ->
                    status.foreground = Palette.danger
                    status.text = "Preset failed: ${error.message}"
                }
            }
        )
    }

    private fun repair() {
        val instance = app.currentInstance() ?: return
        status.foreground = Palette.muted
        status.text = "Checking the files of ${instance.name}…"
        background(
            work = { app.repair(instance) },
            done = { result ->
                result.onSuccess { problems ->
                    status.foreground = if (problems.isEmpty()) Palette.accent else Palette.warning
                    status.text = if (problems.isEmpty()) "All files verified." else "${problems.size} file(s) missing or damaged."
                }
                result.onFailure { error ->
                    status.foreground = Palette.danger
                    status.text = "Repair failed: ${error.message}"
                }
            }
        )
    }

    private fun openFolder() {
        app.currentInstance()?.let { app.openFolder(app.instances.pathsFor(it.name).root) }
    }

    private fun delete(instance: Instance) {
        val answer = JOptionPane.showConfirmDialog(
            this,
            "Delete '${instance.name}'? Its mods, worlds and settings are removed from this PC.",
            "Delete version",
            JOptionPane.OK_CANCEL_OPTION,
            JOptionPane.WARNING_MESSAGE
        )
        if (answer != JOptionPane.OK_OPTION) return
        background(
            work = { app.deleteInstance(instance.name) },
            done = {
                status.foreground = Palette.muted
                status.text = "Deleted ${instance.name}."
                refresh()
            }
        )
    }

    private fun launch(instance: Instance) {
        progress.isVisible = true
        progress.isIndeterminate = true
        status.foreground = Palette.accent
        status.text = "Starting ${instance.name}…"
        background(
            work = { app.play(instance, onLine = {}, onDone = {}) },
            done = { result ->
                progress.isVisible = false
                progress.isIndeterminate = false
                result.onSuccess {
                    status.foreground = Palette.muted
                    status.text = "Game closed after ${"%.1f".format(it.seconds)}s (exit ${it.exitCode})."
                }
                result.onFailure { error ->
                    status.foreground = Palette.danger
                    status.text = "Launch failed: ${error.message}"
                }
            }
        )
    }
}
