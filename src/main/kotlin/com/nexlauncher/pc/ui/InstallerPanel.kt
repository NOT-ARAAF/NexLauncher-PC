package com.nexlauncher.pc.ui

import com.nexlauncher.pc.installer.ContentHub
import com.nexlauncher.pc.installer.ContentKind
import javax.swing.JPanel
import java.awt.BorderLayout
import java.awt.Dimension
import java.awt.GridLayout
import javax.swing.DefaultListModel
import javax.swing.JTextArea
import javax.swing.ListSelectionModel
import javax.swing.SwingUtilities
import javax.swing.border.EmptyBorder

/** Modrinth content for the selected instance: search, install with dependencies. */
class InstallerPanel(app: LauncherState) : Screen(app) {

    private val instanceCombo = combo(listOf<String>())
    private val kindCombo = combo(ContentKind.entries.filter { it != ContentKind.WORLD }.map { it.label }, "Mod")
    private val query = textField("Search Modrinth, for example sodium")
    private val resultsModel = DefaultListModel<String>()
    private val results = themedList(resultsModel).apply { selectionMode = ListSelectionModel.SINGLE_SELECTION }
    private val installButton = NexButton("Install selected", primary = true) { install() }
    private val status = caption("Pick an instance, choose a kind and search.")
    private val log = JTextArea(7, 40).apply {
        isEditable = false
        font = font(11)
        background = Palette.surfaceHigh
        foreground = Palette.muted
        border = EmptyBorder(8, 10, 8, 10)
        lineWrap = true
    }
    private val cache = mutableListOf<ContentHub.HubProject>()

    init {
        background = Palette.background
        border = EmptyBorder(24, 28, 24, 28)

        val header = vertical(heading("Installer"), caption("Content comes from Modrinth. Required dependencies are installed first and every file is verified."))

        val controls = horizontal(kindCombo, query, NexButton("Search") { search() })
        instanceCombo.maximumSize = Dimension(240, 32)

        val listCard = Card(16, Palette.surface, Palette.border, 12).apply {
            add(horizontal(subheading("Results", 13), instanceCombo))
            add(spacer(8))
            add(scroll(results, verticalAlways = true))
        }

        val sideCard = Card(16, Palette.surfaceHigh, Palette.border, 18).apply {
            add(caption("INSTANCE"))
            add(spacer(4))
            add(caption("Content is installed into the selected instance folder."))
            add(spacer(14))
            installButton.alignmentX = LEFT_ALIGNMENT
            installButton.maximumSize = Dimension(240, 42)
            add(installButton)
            add(spacer(12))
            status.alignmentX = LEFT_ALIGNMENT
            add(status)
            add(spacer(12))
            log.alignmentX = LEFT_ALIGNMENT
            add(scroll(log))
        }

        val body = JPanel(GridLayout(1, 2, 16, 0)).apply {
            isOpaque = false
            add(listCard)
            add(sideCard)
        }

        add(header, BorderLayout.NORTH)
        add(controls, BorderLayout.SOUTH)
        add(body, BorderLayout.CENTER)

        results.addListSelectionListener {
            val index = results.selectedIndex
            if (index >= 0) {
                val project = cache.getOrNull(index) ?: return@addListSelectionListener
                status.text = "${project.title} · ${project.author} · ${project.downloads} downloads"
            }
        }
        app.onChange { refresh() }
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
        installButton.isEnabled = current != null
    }

    private fun kind(): ContentKind =
        ContentKind.entries.filter { it != ContentKind.WORLD }
            .firstOrNull { it.label == kindCombo.selectedItem } ?: ContentKind.MOD

    private fun search() {
        val instance = app.currentInstance()
        val kind = kind()
        status.text = "Searching Modrinth for \"${query.text}\"…"
        background(
            work = {
                app.hub.search(
                    kind = kind,
                    query = query.text.trim(),
                    loader = instance?.loader,
                    gameVersion = instance?.baseVersion,
                    limit = 30
                )
            },
            done = { result ->
                resultsModel.clear()
                cache.clear()
                result.onSuccess { projects ->
                    cache += projects
                    projects.forEach { resultsModel.addElement("${it.title}  ·  ${it.author}") }
                    status.text = if (projects.isEmpty()) {
                        "No results. Try another word, or a different loader."
                    } else {
                        "${projects.size} result(s) for Minecraft ${instance?.baseVersion ?: "any version"}."
                    }
                }
                result.onFailure { error ->
                    status.foreground = Palette.danger
                    status.text = "Search failed: ${error.message}"
                }
            }
        )
    }

    private fun install() {
        val instance = app.currentInstance() ?: return
        val project = cache.getOrNull(results.selectedIndex) ?: run {
            status.text = "Select a result first."
            return
        }
        val kind = kind()
        installButton.isEnabled = false
        status.foreground = Palette.muted
        status.text = "Installing ${project.title} into ${instance.name}…"
        background(
            work = {
                app.hub.install(
                    instanceName = instance.name,
                    kind = kind,
                    slug = project.slug,
                    includeDependencies = true
                ) { file, done, total ->
                    SwingUtilities.invokeLater {
                        status.text = "Downloading $file (${if (total > 0) "$done / $total" else done.toString()})"
                    }
                }
            },
            done = { result ->
                installButton.isEnabled = true
                result.onSuccess { report ->
                    status.foreground = Palette.accent
                    status.text = "${report.title} installed · ${report.files.size} file(s)" +
                        if (report.dependencies > 0) " · ${report.dependencies} dependencies" else ""
                    report.files.forEach { append("+ $it") }
                    report.skipped.forEach { append("- $it") }
                }
                result.onFailure { error ->
                    status.foreground = Palette.danger
                    status.text = "Install failed: ${error.message}"
                }
            }
        )
    }

    private fun append(line: String) {
        log.append(if (log.text.isEmpty()) line else "\n$line")
        log.caretPosition = log.document.length
    }
}
