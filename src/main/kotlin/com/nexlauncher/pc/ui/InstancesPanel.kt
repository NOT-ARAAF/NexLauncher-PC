package com.nexlauncher.pc.ui

import com.nexlauncher.pc.instances.Instance
import com.nexlauncher.pc.perf.Presets
import javax.swing.JLabel
import java.awt.BorderLayout
import java.awt.Dimension
import java.awt.GridLayout
import java.awt.GridBagLayout
import javax.swing.Box
import javax.swing.BoxLayout
import javax.swing.DefaultListModel
import javax.swing.JOptionPane
import javax.swing.JPanel
import javax.swing.JTextArea
import javax.swing.ListSelectionModel
import javax.swing.SwingUtilities
import javax.swing.border.EmptyBorder

/** Instance list and the per-instance controls: memory, Java, preset, repair, delete, play. */
class InstancesPanel(app: LauncherState) : Screen(app) {

    private val listModel = DefaultListModel<String>()
    private val list = themedList(listModel).apply { selectionMode = ListSelectionModel.SINGLE_SELECTION }
    private val title = JLabel("No instance").apply {
        font = font(20, java.awt.Font.BOLD)
        foreground = Palette.text
    }
    private val summary = caption("")
    private val details = caption("")
    private val memory = NumberStepper(4096, 512, 32768, 512)
    private val javaCombo = compact(combo(listOf("Automatic")), 360)
    private val presetCombo = compact(combo(Presets.all.map { it.label }, "Balanced"), 360)
    private val status = caption("")
    private val console = JTextArea(7, 40).apply {
        isEditable = false
        font = font(11)
        background = Palette.surfaceHigh
        foreground = Palette.muted
        border = EmptyBorder(8, 10, 8, 10)
        lineWrap = true
    }
    private val playButton = NexButton("Play", primary = true) { play() }
    private val saveButton = NexButton("Save") { save() }

    init {
        background = Palette.background
        border = EmptyBorder(24, 28, 24, 28)

        val header = vertical(heading("Instances"), caption("One folder per profile. Worlds, mods and options never mix."))

        val listCard = Card(16, Palette.surface, Palette.border, 12).apply {
            add(horizontal(subheading("Your instances", 13), NexButton("New", compact = true) { newInstance() }))
            add(spacer(8))
            add(scroll(list, verticalAlways = true))
        }

        val javaItems = mutableListOf("Automatic")
        javaItems += app.javaRuntimes().map { "Java ${it.major} — ${it.executable}" }
        javaItems.forEach { item ->
            if ((0 until javaCombo.itemCount).none { javaCombo.getItemAt(it) == item }) javaCombo.addItem(item)
        }

        val detailCard = Card(16, Palette.surfaceHigh, Palette.border, 20).apply {
            title.alignmentX = LEFT_ALIGNMENT
            add(title)
            summary.alignmentX = LEFT_ALIGNMENT
            add(summary)
            details.alignmentX = LEFT_ALIGNMENT
            add(spacer(4))
            add(details)
            add(spacer(16))
            add(caption("MEMORY (MB)"))
            add(spacer(4))
            add(memory)
            add(spacer(12))
            add(caption("JAVA RUNTIME"))
            add(spacer(4))
            add(javaCombo)
            add(spacer(12))
            add(caption("PERFORMANCE PRESET"))
            add(spacer(4))
            add(presetCombo)
            add(spacer(18))
            add(horizontal(playButton, saveButton))
            add(spacer(8))
            add(horizontal(
                NexButton("Optimise") { optimize() },
                NexButton("Repair files") { repair() },
                NexButton("Open folder") { openFolder() }
            ))
            add(spacer(8))
            add(horizontal(NexButton("Delete", danger = true) { delete() }))
            add(spacer(12))
            status.alignmentX = LEFT_ALIGNMENT
            add(status)
        }

        val consoleCard = Card(16, Palette.surface, Palette.border, 12).apply {
            add(horizontal(subheading("Output", 13), NexButton("Clear", compact = true) { console.text = "" }))
            add(spacer(8))
            console.alignmentX = LEFT_ALIGNMENT
            add(scroll(console))
        }

        val right = JPanel().apply {
            isOpaque = false
            layout = BoxLayout(this, BoxLayout.Y_AXIS)
            add(detailCard)
            add(spacer(12))
            add(consoleCard)
        }

        val body = JPanel(GridLayout(1, 2, 16, 0)).apply {
            isOpaque = false
            add(listCard)
            add(right)
        }

        add(header, BorderLayout.NORTH)
        add(body, BorderLayout.CENTER)

        list.addListSelectionListener {
            val name = list.selectedValue
            if (name != null && name != app.selectedInstance) {
                app.select(name)
                refresh()
            }
        }
        app.onChange { refresh() }
    }

    override fun refresh() {
        val all = app.instanceList()
        val current = app.currentInstance()

        val names = all.map { it.name }
        val existing = (0 until listModel.size()).map { listModel.get(it) }
        if (existing != names) {
            listModel.clear()
            names.forEach { listModel.addElement(it) }
        }
        if (current != null && list.selectedValue != current.name) {
            val index = names.indexOf(current.name)
            if (index >= 0) list.selectedIndex = index
        }

        if (current == null) {
            title.text = "No instance yet"
            summary.text = "Create one from the Versions screen or press New."
            details.text = ""
            playButton.isEnabled = false
            saveButton.isEnabled = false
        } else {
            title.text = current.name
            summary.text = "Minecraft ${current.baseVersion}" +
                (current.loader?.let { " · $it ${current.loaderVersion ?: ""}".trimEnd() } ?: "")
            details.text = "Files: ${app.installer.localMeta(current.versionId)?.let { "installed" } ?: "not installed"}" +
                " · Java: ${current.javaPath ?: "automatic"}" +
                (current.lastPlayed?.let { " · last played ${it.take(16).replace('T', ' ')}" } ?: "")
            memory.amount = current.memoryMb
            playButton.isEnabled = true
            saveButton.isEnabled = true
        }
        status.foreground = Palette.muted
    }

    private fun selected(): Instance? = app.currentInstance()

    private fun save() {
        val instance = selected() ?: return
        val memoryMb = memory.amount
        val javaChoice = javaCombo.selectedItem as? String
        val javaPath = if (javaChoice == null || javaChoice == "Automatic") null else javaChoice.substringAfter("— ").trim()
        background(
            work = { app.updateInstance(instance.copy(memoryMb = memoryMb, javaPath = javaPath)) },
            done = { result ->
                status.foreground = if (result.isSuccess) Palette.accent else Palette.danger
                status.text = result.fold({ "Saved ${it.name}." }, { "Could not save: ${it.message}" })
            }
        )
    }

    private fun play() {
        val instance = selected() ?: return
        playButton.isEnabled = false
        append("Launching ${instance.name}…")
        background(
            work = {
                app.play(instance, onLine = { line -> SwingUtilities.invokeLater { append(line) } }, onDone = {
                    SwingUtilities.invokeLater { playButton.isEnabled = true }
                })
            },
            done = { result ->
                playButton.isEnabled = true
                result.onSuccess { report ->
                    status.foreground = if (report.crashed) Palette.danger else Palette.accent
                    status.text = if (report.crashed) {
                        "Game stopped with code ${report.exitCode}. See the log below."
                    } else {
                        "Game closed normally after ${"%.1f".format(report.seconds)}s."
                    }
                }
                result.onFailure { error ->
                    status.foreground = Palette.danger
                    status.text = "Launch failed: ${error.message}"
                }
            }
        )
    }

    private fun optimize() {
        val instance = selected() ?: return
        val preset = Presets.all.getOrNull(presetCombo.selectedIndex) ?: return
        status.text = "Installing performance mods (${preset.label})…"
        background(
            work = { app.optimize(instance, preset.id) { stage -> SwingUtilities.invokeLater { status.text = stage } } },
            done = { result ->
                result.onSuccess { report ->
                    status.foreground = Palette.accent
                    status.text = "${report.installed.size} mod(s) installed, ${report.skipped.size} skipped · ${preset.label} settings written"
                    report.installed.forEach { append("+ $it") }
                    report.skipped.take(6).forEach { (mod, reason) -> append("- $mod: $reason") }
                }
                result.onFailure { error ->
                    status.foreground = Palette.danger
                    status.text = "Optimise failed: ${error.message}"
                }
            }
        )
    }

    private fun repair() {
        val instance = selected() ?: return
        status.text = "Checking every file…"
        background(
            work = { app.repair(instance) },
            done = { result ->
                result.onSuccess { bad ->
                    status.foreground = if (bad.isEmpty()) Palette.accent else Palette.warning
                    status.text = if (bad.isEmpty()) "All files are valid." else "${bad.size} file(s) need a fix. Install the version again."
                    bad.take(8).forEach { append("missing or corrupt: $it") }
                }
                result.onFailure { error ->
                    status.foreground = Palette.danger
                    status.text = "Repair failed: ${error.message}"
                }
            }
        )
    }

    private fun openFolder() {
        val instance = selected() ?: return
        app.openFolder(app.instances.pathsFor(instance.name).root)
    }

    private fun delete() {
        val instance = selected() ?: return
        val answer = JOptionPane.showConfirmDialog(
            this,
            "Delete '${instance.name}'? Its mods, worlds and options are deleted too.",
            "Delete instance",
            JOptionPane.YES_NO_OPTION,
            JOptionPane.WARNING_MESSAGE
        )
        if (answer != JOptionPane.YES_OPTION) return
        app.deleteInstance(instance.name)
        status.text = "Deleted ${instance.name}."
    }

    private fun newInstance() {
        val candidates = app.paths.versions.toFile().listFiles()
            ?.filter { it.isDirectory }
            ?.map { it.name }
            ?.sortedDescending()
            ?: emptyList()
        if (candidates.isEmpty()) {
            JOptionPane.showMessageDialog(
                this,
                "No Minecraft version is installed yet. Open Versions and download one first.",
                "Nothing to create",
                JOptionPane.INFORMATION_MESSAGE
            )
            return
        }
        val version = (JOptionPane.showInputDialog(
            this,
            "Minecraft version for the new instance:",
            "New instance",
            JOptionPane.PLAIN_MESSAGE,
            null,
            candidates.toTypedArray(),
            candidates.first()
        ) as? String) ?: return
        val name = JOptionPane.showInputDialog(this, "Instance name:", app.suggestInstanceName(version)) ?: return
        background(
            work = {
                val instance = Instance(
                    name = com.nexlauncher.pc.util.sanitizeInstanceName(name),
                    versionId = version,
                    minecraftVersion = version,
                    memoryMb = app.settings().defaultMemoryMb
                )
                app.instances.save(instance)
                app.select(instance.name)
                app.fireChanged()
                instance
            },
            done = { result ->
                result.onSuccess { status.text = "Created ${it.name}." }
                result.onFailure { status.text = "Could not create the instance: ${it.message}" }
            }
        )
        if (candidates.none { app.installer.localMeta(it) != null }) {
            append("Tip: install the version's files from the Versions screen before you press Play.")
        }
    }

    private fun append(line: String) {
        console.append(if (console.text.isEmpty()) line else "\n$line")
        console.caretPosition = console.document.length
    }
}
