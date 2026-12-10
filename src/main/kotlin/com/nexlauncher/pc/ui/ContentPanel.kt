package com.nexlauncher.pc.ui

import com.nexlauncher.pc.installer.ContentHub
import com.nexlauncher.pc.installer.ContentKind
import java.awt.BorderLayout
import java.awt.Component
import java.awt.Dimension
import java.awt.GridLayout
import javax.swing.DefaultListModel
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.JTextArea
import javax.swing.ListSelectionModel
import javax.swing.SwingUtilities
import javax.swing.border.EmptyBorder

/**
 * One Modrinth browser per content kind: Mods, Modpacks, Resource Packs and Shaders.
 *
 * The screen holds no catalogue of its own. Every result, version and dependency comes from
 * the Modrinth API at the moment you press Search, and the installed list comes from what is
 * actually on disk in the selected instance.
 */
class ContentPanel(
    app: LauncherState,
    private val kind: ContentKind,
    private val openScreen: (String) -> Unit
) : Screen(app) {

    private val instanceCombo = combo(listOf<String>())
    private val search = textField("Search Modrinth")
    private val sortCombo = compact(combo(listOf("Most downloads", "Recently updated", "Newest", "Relevance"), "Most downloads"), 170, 32)
    private val resultsModel = DefaultListModel<String>()
    private val results = themedList(resultsModel).apply { selectionMode = ListSelectionModel.SINGLE_SELECTION }
    private val installedModel = DefaultListModel<String>()
    private val installed = themedList(installedModel).apply { selectionMode = ListSelectionModel.SINGLE_SELECTION }
    private val title = JLabel("Search to begin").apply {
        font = font(19, java.awt.Font.BOLD)
        foreground = Palette.text
    }
    private val meta = caption("")
    private val description = JTextArea(4, 30).apply {
        isEditable = false
        isOpaque = false
        font = font(12)
        foreground = Palette.muted
        lineWrap = true
        wrapStyleWord = true
        border = EmptyBorder(0, 0, 0, 0)
    }
    private val status = caption("Ready")
    private val installButton = NexButton(installLabel(), primary = true) { install() }
    private val removeButton = NexButton("Remove", danger = true) { remove() }
    private val updateButton = NexButton("Update all") { updateAll() }
    private val cache = mutableListOf<ContentHub.HubProject>()
    private var installedItems: List<ContentHub.InstalledItem> = emptyList()

    private fun installLabel(): String = when (kind) {
        ContentKind.MODPACK -> "Install modpack"
        ContentKind.RESOURCE_PACK -> "Install pack"
        ContentKind.SHADER -> "Install shader"
        else -> "Install mod"
    }

    init {
        background = Palette.background
        border = EmptyBorder(22, 26, 22, 26)

        val header = JPanel(BorderLayout()).apply {
            isOpaque = false
            val text = vertical(heading(kindTitle(), 24), caption(subtitle()))
            add(text, BorderLayout.WEST)
            add(horizontal(instanceCombo, NexButton("Refresh") { refreshInstalled() }), BorderLayout.EAST)
            instanceCombo.preferredSize = Dimension(230, 32)
            instanceCombo.maximumSize = Dimension(230, 32)
            border = EmptyBorder(0, 0, 16, 0)
        }

        val searchRow = JPanel(BorderLayout(8, 0)).apply {
            isOpaque = false
            search.maximumSize = Dimension(Int.MAX_VALUE, 32)
            add(search, BorderLayout.CENTER)
            add(horizontal(sortCombo, NexButton("Search", primary = true) { runSearch() }), BorderLayout.EAST)
            border = EmptyBorder(0, 0, 0, 0)
        }

        val resultsCard = Card(16, Palette.surface, Palette.border, 12).apply {
            add(subheading("Modrinth results", 13))
            add(spacer(8))
            add(searchRow)
            add(spacer(8))
            add(scroll(results, verticalAlways = true))
        }

        val detailCard = Card(16, Palette.surfaceHigh, Palette.border, 16).apply {
            title.alignmentX = Component.LEFT_ALIGNMENT
            add(title)
            meta.alignmentX = Component.LEFT_ALIGNMENT
            add(meta)
            add(spacer(6))
            description.alignmentX = Component.LEFT_ALIGNMENT
            description.maximumSize = Dimension(Int.MAX_VALUE, 96)
            add(description)
            add(spacer(10))
            add(horizontal(installButton, NexButton("Open page") { openProjectPage() }))
            add(spacer(8))
            status.alignmentX = Component.LEFT_ALIGNMENT
            add(status)
        }

        val installedCard = Card(16, Palette.surface, Palette.border, 12).apply {
            add(horizontal(subheading("Installed in this instance", 13), updateButton, removeButton))
            add(spacer(8))
            add(scroll(installed, verticalAlways = true))
        }

        val right = JPanel().apply {
            isOpaque = false
            layout = javax.swing.BoxLayout(this, javax.swing.BoxLayout.Y_AXIS)
            detailCard.maximumSize = Dimension(Int.MAX_VALUE, 290)
            add(detailCard)
            add(spacer(12))
            installedCard.alignmentX = Component.LEFT_ALIGNMENT
            add(installedCard)
        }

        val body = JPanel(GridLayout(1, 2, 14, 0)).apply {
            isOpaque = false
            add(resultsCard)
            add(right)
        }

        add(header, BorderLayout.NORTH)
        add(body, BorderLayout.CENTER)

        results.addListSelectionListener {
            val project = cache.getOrNull(results.selectedIndex) ?: return@addListSelectionListener
            showProject(project)
        }
        search.addActionListener { runSearch() }
        instanceCombo.addActionListener {
            val name = instanceCombo.selectedItem as? String
            if (name != null && name != app.selectedInstance) {
                app.select(name)
                refreshInstalled()
            }
        }
        app.onChange { refresh() }
        refresh()
        if (kind != ContentKind.MODPACK) runSearch()
    }

    private fun kindTitle(): String = when (kind) {
        ContentKind.MOD -> "Mods"
        ContentKind.MODPACK -> "Modpacks"
        ContentKind.RESOURCE_PACK -> "Resource Packs"
        ContentKind.SHADER -> "Shaders"
        else -> "Content"
    }

    private fun subtitle(): String = when (kind) {
        ContentKind.MODPACK -> "Installs into its own profile. Existing profiles are never touched."
        ContentKind.RESOURCE_PACK -> "Downloaded into this profile's resourcepacks folder."
        ContentKind.SHADER -> "Downloaded into this profile's shaderpacks folder. A shader loader mod is needed to use them in game."
        else -> "Downloaded into this profile's mods folder, with required dependencies from Modrinth."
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
        refreshInstalled()
    }

    private fun refreshInstalled() {
        val instance = app.currentInstance()
        if (instance == null) {
            installedItems = emptyList()
            installedModel.clear()
            return
        }
        installedItems = app.installedContent(instance).filter { it.kind == kind }
        val labels = installedItems.map { "${it.title}  ·  ${it.versionNumber.ifBlank { it.versionId.take(8) }}" }
        val existing = (0 until installedModel.size()).map { installedModel.get(it) }
        if (existing != labels) {
            installedModel.clear()
            labels.forEach { installedModel.addElement(it) }
        }
        removeButton.isEnabled = installedItems.isNotEmpty()
        updateButton.isEnabled = installedItems.isNotEmpty()
    }

    private fun runSearch() {
        val instance = app.currentInstance()
        status.foreground = Palette.muted
        status.text = "Searching Modrinth…"
        val sort = when (sortCombo.selectedItem) {
            "Recently updated" -> "updated"
            "Newest" -> "newest"
            "Relevance" -> "relevance"
            else -> "downloads"
        }
        background(
            work = {
                app.hub.search(
                    kind = kind,
                    query = search.text.trim(),
                    loader = instance?.loader,
                    gameVersion = instance?.baseVersion,
                    sort = sort,
                    limit = 40
                )
            },
            done = { result ->
                resultsModel.clear()
                cache.clear()
                result.onSuccess { projects ->
                    cache += projects
                    projects.forEach { resultsModel.addElement("${it.title}  ·  ${it.author}") }
                    status.foreground = if (projects.isEmpty()) Palette.warning else Palette.muted
                    status.text = when {
                        projects.isEmpty() -> "No results for this search and filter."
                        else -> "${projects.size} results · Minecraft ${instance?.baseVersion ?: "any version"}" +
                            (instance?.loader?.let { " · $it" } ?: "")
                    }
                }
                result.onFailure { error ->
                    status.foreground = Palette.danger
                    status.text = "Search failed: ${error.message}"
                }
            }
        )
    }

    private fun showProject(project: ContentHub.HubProject) {
        title.text = project.title
        meta.text = buildString {
            if (project.author.isNotBlank()) append(project.author).append(" · ")
            append("${project.downloads} downloads")
            if (project.gameVersions.isNotEmpty()) {
                append(" · ").append(project.gameVersions.take(4).joinToString(", "))
                if (project.gameVersions.size > 4) append("…")
            }
        }
        description.text = project.description.ifBlank { "No description." }
        status.foreground = Palette.muted
        status.text = if (project.categories.isEmpty()) "Ready" else project.categories.joinToString(" · ")
    }

    private fun openProjectPage() {
        val project = cache.getOrNull(results.selectedIndex) ?: return
        app.openUrl("https://modrinth.com/${kind.modrinthType}/${project.slug}")
    }

    private fun install() {
        val instance = app.currentInstance() ?: return
        val project = cache.getOrNull(results.selectedIndex) ?: run {
            status.foreground = Palette.warning
            status.text = "Pick a result first."
            return
        }
        installButton.isEnabled = false
        status.foreground = Palette.muted
        status.text = "Installing ${project.title}…"
        background(
            work = {
                app.installContent(instance, kind, project.slug, project.title) { file ->
                    SwingUtilities.invokeLater {
                        status.text = "Downloading $file"
                    }
                }
            },
            done = { result ->
                installButton.isEnabled = true
                result.onSuccess { report ->
                    status.foreground = Palette.accent
                    status.text = buildString {
                        append("${report.title} installed · ${report.files.size} file(s)")
                        if (report.dependencies > 0) append(" · ${report.dependencies} dependencies")
                        report.instance?.let { append(" · profile '$it' created") }
                    }
                    refreshInstalled()
                    if (report.instance != null) openScreen("play")
                }
                result.onFailure { error ->
                    status.foreground = Palette.danger
                    status.text = "Install failed: ${error.message}"
                }
            }
        )
    }

    private fun remove() {
        val instance = app.currentInstance() ?: return
        val item = installedItems.getOrNull(installed.selectedIndex) ?: run {
            status.foreground = Palette.warning
            status.text = "Select an installed item first."
            return
        }
        status.foreground = Palette.muted
        status.text = "Removing ${item.title}…"
        background(
            work = { app.removeContent(instance, item.slug.ifBlank { item.projectId }) },
            done = { result ->
                result.onSuccess {
                    status.foreground = Palette.accent
                    status.text = "Removed $it from ${instance.name}."
                    refreshInstalled()
                    refresh()
                }
                result.onFailure { error ->
                    status.foreground = Palette.danger
                    status.text = "Could not remove: ${error.message}"
                }
            }
        )
    }

    private fun updateAll() {
        val instance = app.currentInstance() ?: return
        updateButton.isEnabled = false
        status.foreground = Palette.muted
        status.text = "Checking Modrinth for newer builds…"
        background(
            work = { app.updateContent(instance) },
            done = { result ->
                updateButton.isEnabled = true
                result.onSuccess { messages ->
                    status.foreground = Palette.accent
                    status.text = messages.take(3).joinToString(" · ")
                    refreshInstalled()
                }
                result.onFailure { error ->
                    status.foreground = Palette.danger
                    status.text = "Update failed: ${error.message}"
                }
            }
        )
    }
}
