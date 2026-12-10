package com.nexlauncher.pc.ui

import java.awt.BorderLayout
import java.awt.Dimension
import java.awt.GridLayout
import java.io.File
import javax.swing.DefaultListModel
import javax.swing.JFileChooser
import javax.swing.JList
import javax.swing.JPanel
import javax.swing.ListSelectionModel
import javax.swing.UIManager
import javax.swing.border.EmptyBorder
import javax.swing.filechooser.FileNameExtensionFilter

/**
 * Worlds of the selected profile: what is on disk, plus real import and export.
 *
 * Import accepts the zips players actually share (the world folder inside, or the folder
 * itself) and refuses anything without a `level.dat`. Export writes the same structure back.
 */
class WorldsPanel(app: LauncherState) : Screen(app) {

    private val instanceCombo = combo(listOf<String>())
    private val model = DefaultListModel<String>()
    private val list = themedList(model).apply { selectionMode = ListSelectionModel.SINGLE_SELECTION }
    private val status = caption("Pick a world, or import a zip.")
    private val details = caption("")
    private val openButton = NexButton("Open folder") { openFolder() }
    private val exportButton = NexButton("Export") { export() }
    private val deleteButton = NexButton("Delete", danger = true) { delete() }
    private var worlds: List<com.nexlauncher.pc.installer.ContentHub.WorldItem> = emptyList()

    init {
        background = Palette.background
        border = EmptyBorder(22, 26, 22, 26)

        instanceCombo.maximumSize = Dimension(230, 32)
        val header = JPanel(BorderLayout()).apply {
            isOpaque = false
            add(vertical(heading("Worlds", 24), caption("Single-player saves of the selected profile. Import a zip, export a copy, or open the folder.")), BorderLayout.WEST)
            add(horizontal(instanceCombo), BorderLayout.EAST)
            border = EmptyBorder(0, 0, 16, 0)
        }

        val listCard = Card(16, Palette.surface, Palette.border, 12).apply {
            add(horizontal(subheading("Saves", 13), NexButton("Import zip") { importWorld() }, NexButton("Refresh") { refresh() }))
            add(spacer(8))
            add(scroll(list, verticalAlways = true))
        }

        val detailCard = Card(16, Palette.surfaceHigh, Palette.border, 18).apply {
            add(subheading("Selected world", 14))
            add(spacer(8))
            details.alignmentX = java.awt.Component.LEFT_ALIGNMENT
            add(details)
            add(spacer(16))
            add(horizontal(openButton, exportButton))
            add(spacer(8))
            add(horizontal(deleteButton))
            add(spacer(14))
            status.alignmentX = java.awt.Component.LEFT_ALIGNMENT
            add(status)
            add(spacer(10))
            add(caption("Worlds can only be imported and exported as files. Modrinth does not publish a world project type, so this launcher does not pretend to browse one."))
        }

        val body = JPanel(GridLayout(1, 2, 14, 0)).apply {
            isOpaque = false
            add(listCard)
            add(detailCard)
        }

        add(header, BorderLayout.NORTH)
        add(body, BorderLayout.CENTER)

        list.addListSelectionListener { showSelected() }
        instanceCombo.addActionListener {
            (instanceCombo.selectedItem as? String)?.let { name ->
                if (name != app.selectedInstance) {
                    app.select(name)
                    refresh()
                }
            }
        }
        app.onChange { refresh() }
        refresh()
    }

    override fun refresh() {
        val names = app.instanceList().map { it.name }
        val items = (0 until instanceCombo.itemCount).map { instanceCombo.getItemAt(it) }
        if (items != names) {
            val previous = instanceCombo.selectedItem as? String
            instanceCombo.removeAllItems()
            names.forEach { instanceCombo.addItem(it) }
            if (previous in names) instanceCombo.selectedItem = previous
        }
        val current = app.currentInstance()
        if (current != null && instanceCombo.selectedItem != current.name) instanceCombo.selectedItem = current.name

        worlds = current?.let { app.worlds(it) } ?: emptyList()
        val labels = worlds.map { it.name }
        val existing = (0 until model.size()).map { model.get(it) }
        if (existing != labels) {
            val selected = list.selectedValue
            model.clear()
            labels.forEach { model.addElement(it) }
            if (selected in labels) list.setSelectedValue(selected, true)
        }
        val enabled = worlds.isNotEmpty()
        openButton.isEnabled = enabled
        exportButton.isEnabled = enabled
        deleteButton.isEnabled = enabled
        if (!enabled) details.text = "No worlds in this profile yet."
        showSelected()
    }

    private fun showSelected() {
        val world = worlds.getOrNull(list.selectedIndex) ?: run {
            details.text = if (worlds.isEmpty()) "No worlds in this profile yet." else "Pick a world from the list."
            return
        }
        details.text = "${world.name} · ${com.nexlauncher.pc.util.Sizes.human(world.size)}" +
            (if (world.hasIcon) " · has icon" else "")
    }

    private fun importWorld() {
        val instance = app.currentInstance() ?: return
        val chooser = JFileChooser().apply {
            dialogTitle = "Import a world zip"
            fileFilter = FileNameExtensionFilter("World archive (*.zip)", "zip")
        }
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return
        val file = chooser.selectedFile
        status.foreground = Palette.muted
        status.text = "Importing ${file.name}…"
        background(
            work = { app.importWorld(instance, file.toPath()) },
            done = { result ->
                result.onSuccess { world ->
                    status.foreground = Palette.accent
                    status.text = "Imported '${world.name}' (${com.nexlauncher.pc.util.Sizes.human(world.size)})."
                    refresh()
                }
                result.onFailure { error ->
                    status.foreground = Palette.danger
                    status.text = "Import failed: ${error.message}"
                }
            }
        )
    }

    private fun export() {
        val instance = app.currentInstance() ?: return
        val world = worlds.getOrNull(list.selectedIndex) ?: return
        val chooser = JFileChooser().apply {
            dialogTitle = "Export ${world.name}"
            selectedFile = File("${world.name}.zip")
        }
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return
        val target = chooser.selectedFile.let { if (it.name.endsWith(".zip")) it else File(it.parentFile, it.name + ".zip") }
        status.foreground = Palette.muted
        status.text = "Exporting…"
        background(
            work = { app.exportWorld(instance, world.name, target.toPath()) },
            done = { result ->
                result.onSuccess {
                    status.foreground = Palette.accent
                    status.text = "Exported to $it"
                }
                result.onFailure { error ->
                    status.foreground = Palette.danger
                    status.text = "Export failed: ${error.message}"
                }
            }
        )
    }

    private fun delete() {
        val instance = app.currentInstance() ?: return
        val world = worlds.getOrNull(list.selectedIndex) ?: return
        val answer = javax.swing.JOptionPane.showConfirmDialog(
            this,
            "Delete '${world.name}'? This removes the world folder from ${instance.name}.",
            "Delete world",
            javax.swing.JOptionPane.YES_NO_OPTION,
            javax.swing.JOptionPane.WARNING_MESSAGE
        )
        if (answer != javax.swing.JOptionPane.YES_OPTION) return
        background(
            work = { app.deleteWorld(instance, world.name) },
            done = { result ->
                result.onSuccess {
                    status.foreground = Palette.accent
                    status.text = "Deleted '${world.name}'."
                    refresh()
                }
                result.onFailure { error ->
                    status.foreground = Palette.danger
                    status.text = "Delete failed: ${error.message}"
                }
            }
        )
    }

    private fun openFolder() {
        val instance = app.currentInstance() ?: return
        val world = worlds.getOrNull(list.selectedIndex)
        val path = world?.path ?: app.instances.pathsFor(instance.name).saves
        app.openFolder(path)
    }
}
