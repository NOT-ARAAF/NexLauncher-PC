package com.nexlauncher.pc.ui

import com.nexlauncher.pc.mc.VersionManifest
import com.nexlauncher.pc.mc.VersionSummary
import javax.swing.JLabel
import java.awt.BorderLayout
import java.awt.Dimension
import java.awt.GridLayout
import javax.swing.Box
import javax.swing.BoxLayout
import javax.swing.DefaultListModel
import javax.swing.JPanel
import javax.swing.JProgressBar
import javax.swing.ListSelectionModel
import javax.swing.SwingUtilities
import javax.swing.border.EmptyBorder

/** Browse Mojang's manifest, download a version and create an instance from it. */
class VersionsPanel(app: LauncherState, private val openScreen: (String) -> Unit) : Screen(app) {

    private val search = compact(textField("Search a version, for example 1.21.4"), 320)
    private val typeFilter = compact(combo(listOf("Releases", "Snapshots", "All"), "Releases"), 150)
    private val listModel = DefaultListModel<VersionSummary>()
    private val list = themedList(listModel).apply { selectionMode = ListSelectionModel.SINGLE_SELECTION }
    private val loaderCombo = compact(combo(listOf("Vanilla", "Fabric"), "Vanilla"), 320)
    private val nameField = compact(textField("Instance name"), 320)
    private val installButton = NexButton("Download and create instance", primary = true) { install() }
    private val refreshButton = NexButton("Refresh") { loadVersions() }
    private val status = caption("Loading the version list…")
    private val progress = progressBar().apply {
        isVisible = false
        isStringPainted = true
    }
    private var allVersions: List<VersionSummary> = emptyList()
    private var selectedVersion: String? = null

    init {
        background = Palette.background
        border = EmptyBorder(24, 28, 24, 28)

        val header = vertical(
            heading("Versions"),
            caption("Every release and snapshot from Mojang. Downloads are SHA-1 verified and resumable.")
        )

        val filters = horizontal(typeFilter, search, refreshButton)

        val listCard = Card(16, Palette.surface, Palette.border, 12).apply {
            add(scroll(list, verticalAlways = true))
        }
        listCard.preferredSize = Dimension(360, 480)

        val detail = Card(16, Palette.surfaceHigh, Palette.border, 20).apply {
            add(caption("SELECTED VERSION"))
            add(spacer(6))
            selectedText = JLabel("Pick a version on the left")
            selectedText.font = font(20, java.awt.Font.BOLD)
            selectedText.foreground = Palette.text
            add(selectedText)
            add(spacer(4))
            detailCaption = caption("")
            add(detailCaption)
            add(spacer(18))
            add(caption("LOADER"))
            add(spacer(6))
            loaderCombo.maximumSize = Dimension(320, 32)
            loaderCombo.alignmentX = LEFT_ALIGNMENT
            add(loaderCombo)
            add(spacer(14))
            add(caption("INSTANCE NAME"))
            add(spacer(6))
            nameField.maximumSize = Dimension(320, 32)
            nameField.alignmentX = LEFT_ALIGNMENT
            add(nameField)
            add(spacer(18))
            installButton.alignmentX = LEFT_ALIGNMENT
            installButton.maximumSize = Dimension(280, 42)
            installButton.preferredSize = Dimension(280, 42)
            add(installButton)
            add(spacer(12))
            status.alignmentX = LEFT_ALIGNMENT
            add(status)
            add(spacer(6))
            progress.alignmentX = LEFT_ALIGNMENT
            add(progress)
            add(Box.createVerticalGlue() as javax.swing.JComponent)
        }

        val body = JPanel(GridLayout(1, 2, 16, 0)).apply {
            isOpaque = false
            add(listCard)
            add(detail)
        }

        add(header, BorderLayout.NORTH)
        add(body, BorderLayout.CENTER)
        add(filters, BorderLayout.SOUTH)

        list.addListSelectionListener {
            val version = list.selectedValue ?: return@addListSelectionListener
            selectedVersion = version.id
            selectedText.text = version.id
            detailCaption.text = "${version.type.replaceFirstChar { it.uppercase() }} · released ${version.releaseTime.take(10)} · ${installedLabel(version.id)}"
            nameField.text = app.suggestInstanceName(version.id)
            installButton.isEnabled = true
        }
        installButton.isEnabled = false
        search.addCaretListener { filter() }
        typeFilter.addActionListener { filter() }
        app.onChange { refresh() }

        loadVersions()
    }

    private lateinit var selectedText: javax.swing.JLabel
    private lateinit var detailCaption: javax.swing.JLabel

    private fun installedLabel(versionId: String): String =
        if (app.installer.localMeta(versionId) == null) "not installed" else "already installed"

    private fun loadVersions() {
        status.text = "Loading the version list from Mojang…"
        status.foreground = Palette.muted
        refreshButton.isEnabled = false
        background(
            work = { VersionManifest.fetch() },
            done = { result ->
                refreshButton.isEnabled = true
                result.onSuccess { manifest ->
                    allVersions = manifest.versions
                    filter()
                    status.text = "${allVersions.size} versions available · newest release ${manifest.latestRelease}"
                }
                result.onFailure { error ->
                    status.text = "Could not load the version list: ${error.message}"
                    status.foreground = Palette.danger
                }
            }
        )
    }

    private fun filter() {
        val query = search.text.trim()
        val type = typeFilter.selectedItem as? String ?: "Releases"
        val filtered = allVersions.filter { version ->
            val typeOk = when (type) {
                "Releases" -> version.type == "release"
                "Snapshots" -> version.type == "snapshot"
                else -> true
            }
            typeOk && (query.isEmpty() || version.id.contains(query, ignoreCase = true))
        }
        val keep = selectedVersion
        listModel.clear()
        filtered.take(1200).forEach { listModel.addElement(it) }
        if (keep != null) {
            val index = (0 until listModel.size()).firstOrNull { listModel.get(it).id == keep }
            if (index != null) list.selectedIndex = index
        }
    }

    private fun install() {
        val version = selectedVersion ?: return
        val loader = if (loaderCombo.selectedItem == "Fabric") "fabric" else null
        val name = nameField.text.trim().ifBlank { app.suggestInstanceName(version) }
        installButton.isEnabled = false
        progress.isVisible = true
        progress.isIndeterminate = true
        status.foreground = Palette.muted
        status.text = "Preparing $version…"
        background(
            work = {
                app.installVersion(
                    versionId = version,
                    loader = loader,
                    onStage = { stage ->
                        SwingUtilities.invokeLater {
                            status.text = stage
                            progress.isIndeterminate = true
                        }
                    },
                    onProgress = { done, total ->
                        SwingUtilities.invokeLater {
                            progress.isIndeterminate = false
                            progress.maximum = total.coerceAtLeast(1)
                            progress.value = done
                            progress.string = "$done / $total files"
                        }
                    }
                )
            },
            done = { result ->
                installButton.isEnabled = true
                progress.isVisible = false
                result.onSuccess { outcome ->
                    status.foreground = if (outcome.report.failures.isEmpty()) Palette.accent else Palette.warning
                    status.text = outcome.describe()
                    runCatching { app.createInstance(name, outcome) }
                        .onSuccess { instance ->
                            status.text = "${outcome.describe()} · instance '${instance.name}' created"
                            openScreen("home")
                        }
                        .onFailure { error -> status.text = "${outcome.describe()} · ${error.message}" }
                }
                result.onFailure { error ->
                    status.foreground = Palette.danger
                    status.text = "Install failed: ${error.message}"
                }
            }
        )
    }

    override fun refresh() {
        if (selectedVersion != null) installButton.isEnabled = true
        if (nameField.text.isBlank() && selectedVersion != null) nameField.text = app.suggestInstanceName(selectedVersion!!)
        if (selectedVersion != null) {
            detailCaption.text = detailCaption.text.replace(Regex("· (already installed|not installed).*$"), "· ${installedLabel(selectedVersion!!)}")
        }
    }
}
