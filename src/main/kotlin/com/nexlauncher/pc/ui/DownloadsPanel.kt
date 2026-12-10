package com.nexlauncher.pc.ui

import java.awt.BorderLayout
import java.awt.Component
import java.awt.Dimension
import java.awt.Font
import javax.swing.Box
import javax.swing.BoxLayout
import javax.swing.JComponent
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.JProgressBar
import javax.swing.Timer
import javax.swing.border.EmptyBorder

/**
 * Live download list. Every row is a task the engine reported through [DownloadCenter];
 * the byte counts and the state come from the work itself, so an idle launcher shows an
 * empty list rather than a moving bar.
 */
class DownloadsPanel(app: LauncherState) : Screen(app) {

    private val list = JPanel().apply {
        isOpaque = false
        layout = BoxLayout(this, BoxLayout.Y_AXIS)
    }
    private val summary = caption("Nothing downloading")
    private var shown: List<DownloadCenter.Task> = emptyList()
    private val timer = Timer(700) { if (isShowing) render() }

    init {
        background = Palette.background
        border = EmptyBorder(18, 26, 18, 26)

        val header = JPanel(BorderLayout()).apply {
            isOpaque = false
            add(
                JPanel().apply {
                    isOpaque = false
                    layout = BoxLayout(this, BoxLayout.Y_AXIS)
                    add(heading("Downloads", 24))
                    add(caption("Everything the launcher is fetching right now, and what it finished."))
                },
                BorderLayout.WEST
            )
            add(horizontal(NexButton("Clear finished", compact = true) { clearFinished() }), BorderLayout.EAST)
            border = EmptyBorder(0, 0, 14, 0)
        }

        val body = Card(16, Palette.surface, Palette.border, 14).apply {
            add(horizontal(subheading("Activity", 14), glue(), summary))
            add(spacer(10))
            val scroll = scroll(list, verticalAlways = true)
            scroll.alignmentX = Component.LEFT_ALIGNMENT
            add(scroll)
        }

        add(header, BorderLayout.NORTH)
        add(body, BorderLayout.CENTER)
        timer.start()
        app.onChange { render() }
    }

    override fun refresh() = render()

    private fun clearFinished() {
        app.downloads.clearFinished()
        render()
    }

    private fun render() {
        val tasks = app.downloads.all()
        summary.text = when (val active = app.downloads.active()) {
            0 -> if (tasks.isEmpty()) "Nothing downloading" else "${tasks.size} finished"
            else -> "$active active"
        }
        summary.foreground = if (app.downloads.active() > 0) Palette.accent else Palette.muted
        if (tasks == shown) return
        shown = tasks

        list.removeAll()
        if (tasks.isEmpty()) {
            list.add(
                JPanel(BorderLayout()).apply {
                    isOpaque = false
                    border = EmptyBorder(18, 4, 18, 4)
                    add(caption("No downloads yet. Installing a version, a mod or a pack will show up here."), BorderLayout.WEST)
                }
            )
        }
        tasks.take(40).forEach { task ->
            list.add(row(task))
            list.add(Box.createVerticalStrut(8))
        }
        list.revalidate()
        list.repaint()
    }

    private fun row(task: DownloadCenter.Task): JComponent {
        val percent = when (task.state) {
            DownloadCenter.State.DONE -> 100
            DownloadCenter.State.FAILED -> 0
            else -> task.percent
        }
        val bar = JProgressBar(0, 100).apply {
            value = percent
            isStringPainted = true
            string = "$percent%"
            isBorderPainted = false
            font = font(10)
            foreground = when (task.state) {
                DownloadCenter.State.FAILED -> Palette.danger
                DownloadCenter.State.DONE -> Palette.accent
                else -> Palette.info
            }
            background = Palette.surfaceHigh
            preferredSize = Dimension(100, 10)
            maximumSize = Dimension(Int.MAX_VALUE, 10)
            alignmentX = Component.LEFT_ALIGNMENT
        }
        val tone = when (task.state) {
            DownloadCenter.State.RUNNING -> Palette.info
            DownloadCenter.State.DONE -> Palette.accent
            DownloadCenter.State.FAILED -> Palette.danger
        }
        return Card(12, Palette.surfaceHigh, Palette.border, 12).apply {
            maximumSize = Dimension(Int.MAX_VALUE, 84)
            alignmentX = Component.LEFT_ALIGNMENT
            add(
                horizontal(
                    JLabel(task.title).apply {
                        font = font(14, Font.BOLD)
                        foreground = Palette.text
                    },
                    glue(),
                    Pill(task.state.name, tone),
                    caption(task.started, Palette.muted, 11)
                )
            )
            add(spacer(4))
            add(bar)
            add(spacer(4))
            add(caption(task.note.ifBlank { task.detail }, Palette.muted, 11))
        }
    }
}
