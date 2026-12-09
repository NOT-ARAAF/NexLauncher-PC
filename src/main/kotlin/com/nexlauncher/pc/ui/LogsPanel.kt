package com.nexlauncher.pc.ui

import java.awt.BorderLayout
import java.awt.Dimension
import java.io.File
import javax.swing.JTextArea
import javax.swing.border.EmptyBorder
import javax.swing.SwingUtilities

/** The newest launch log of the selected instance, plus the live launch output. */
class LogsPanel(app: LauncherState) : Screen(app) {

    private val instanceCombo = combo(listOf<String>())
    private val text = JTextArea().apply {
        isEditable = false
        font = font(11)
        background = Palette.surface
        foreground = Palette.muted
        border = EmptyBorder(10, 12, 10, 12)
        lineWrap = false
        tabSize = 4
    }
    private val status = caption("")

    init {
        background = Palette.background
        border = EmptyBorder(24, 28, 24, 28)

        instanceCombo.maximumSize = Dimension(260, 32)
        val header = vertical(heading("Logs"), caption("The newest launch log of the instance, and everything the window printed during this session."))

        val card = Card(16, Palette.surface, Palette.border, 12).apply {
            add(horizontal(instanceCombo, NexButton("Refresh") { load() }, NexButton("Open log folder") {
                app.openFolder(app.paths.logs)
            }, NexButton("Clear view", compact = true) { text.text = "" }))
            add(spacer(8))
            add(scroll(text, verticalAlways = true))
            add(spacer(6))
            status.alignmentX = LEFT_ALIGNMENT
            add(status)
        }

        add(header, BorderLayout.NORTH)
        add(card, BorderLayout.CENTER)

        instanceCombo.addActionListener {
            (instanceCombo.selectedItem as? String)?.let { app.select(it) }
            load()
        }
        app.onChange {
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
        }
    }

    override fun refresh() {
        load()
    }

    private fun load() {
        val instance = app.currentInstance()
        if (instance == null) {
            status.text = "No instance yet."
            return
        }
        val newest = app.newestLog(instance)
        background(
            work = {
                buildString {
                    if (newest != null) {
                        val lines = runCatching { File(newest.toString()).readLines() }.getOrElse { emptyList() }
                        append("=== ${newest.fileName} (${lines.size} lines) ===\n")
                        append(lines.takeLast(600).joinToString("\n"))
                    } else {
                        append("No launch log for ${instance.name} yet. Start the game once.\n")
                    }
                    if (app.launchLog.isNotEmpty()) {
                        append("\n\n=== this session ===\n")
                        append(app.launchLog.takeLast(300).joinToString("\n"))
                    }
                }
            },
            done = { result ->
                result.onSuccess { content ->
                    text.text = content
                    text.caretPosition = 0
                    status.text = newest?.let { "Showing $it" } ?: "No log file yet."
                }
                result.onFailure { error -> status.text = "Could not read the log: ${error.message}" }
            }
        )
    }
}
