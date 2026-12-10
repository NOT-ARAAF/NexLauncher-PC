package com.nexlauncher.pc.ui

import com.nexlauncher.pc.instances.Instance
import com.nexlauncher.pc.mc.LaunchResult
import java.awt.BorderLayout
import java.awt.Component
import java.awt.Dimension
import java.awt.Font
import java.awt.GridLayout
import javax.swing.Box
import javax.swing.BoxLayout
import javax.swing.JComponent
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.JTextArea
import javax.swing.SwingUtilities
import javax.swing.border.EmptyBorder

/**
 * Dashboard: one large launch banner, the state of the account, the game files and the
 * downloads, then a row of installed versions and the live console.
 *
 * The banner reads the selected instance from the engine; nothing on this screen is a mock.
 */
class HomePanel(app: LauncherState, private val openScreen: (String) -> Unit) : Screen(app) {

    private val heroTitle = JLabel("No version yet").apply {
        font = font(30, Font.BOLD)
        foreground = Palette.text
    }
    private val heroSub = caption("Install a version to begin.")
    private val heroPill = Pill("SETUP", Palette.warning)
    private val launchButton = NexButton("LAUNCH GAME", primary = true) { play() }.apply {
        font = font(17, Font.BOLD)
        preferredSize = Dimension(230, 56)
        maximumSize = Dimension(230, 56)
    }
    private val launchStatus = caption("")
    private val progress = progressBar().apply { isVisible = false }

    private val accountValue = cardValue("Offline")
    private val memoryValue = cardValue("—")
    private val filesValue = cardValue("—")
    private val javaValue = cardValue("—")
    private val downloadValue = cardValue("0")

    private val versionRow = JPanel(GridLayout(1, 3, 14, 0)).apply { isOpaque = false }
    private val console = JTextArea(4, 40).apply {
        isEditable = false
        font = font(11)
        background = Palette.surface
        foreground = Palette.muted
        border = EmptyBorder(8, 10, 8, 10)
        lineWrap = true
        wrapStyleWord = true
    }

    init {
        background = Palette.background
        border = EmptyBorder(18, 26, 18, 26)

        val hero = HeroBanner().apply {
            maximumSize = Dimension(Int.MAX_VALUE, 208)
            preferredSize = Dimension(800, 208)
            add(
                JPanel(BorderLayout()).apply {
                    isOpaque = false
                    add(
                        JPanel().apply {
                            isOpaque = false
                            layout = BoxLayout(this, BoxLayout.Y_AXIS)
                            add(horizontal(caption("MINECRAFT: JAVA EDITION"), heroPill))
                            add(Box.createVerticalStrut(10))
                            heroTitle.alignmentX = Component.LEFT_ALIGNMENT
                            add(heroTitle)
                            heroSub.alignmentX = Component.LEFT_ALIGNMENT
                            add(heroSub)
                            add(Box.createVerticalGlue())
                        },
                        BorderLayout.CENTER
                    )
                    add(
                        JPanel().apply {
                            isOpaque = false
                            layout = BoxLayout(this, BoxLayout.Y_AXIS)
                            launchButton.alignmentX = Component.CENTER_ALIGNMENT
                            add(launchButton)
                            add(Box.createVerticalStrut(8))
                            launchStatus.alignmentX = Component.CENTER_ALIGNMENT
                            add(launchStatus)
                            add(Box.createVerticalStrut(6))
                            progress.alignmentX = Component.CENTER_ALIGNMENT
                            progress.maximumSize = Dimension(230, 16)
                            progress.preferredSize = Dimension(230, 16)
                            add(progress)
                        },
                        BorderLayout.EAST
                    )
                }
            )
        }

        val stats = JPanel(GridLayout(1, 4, 14, 0)).apply {
            isOpaque = false
            add(statCard("ACCOUNT", accountValue, "Microsoft sign-in") { openScreen("accounts") })
            add(statCard("MEMORY", memoryValue, "Allocated to the game") { openScreen("play") })
            add(statCard("JAVA", javaValue, "Runtime found on this PC") { openScreen("settings") })
            add(statCard("GAME FILES", filesValue, "Minecraft files on disk") { openScreen("versions") })
        }

        val versionsCard = Card(16, Palette.surface, Palette.border, 16).apply {
            add(horizontal(subheading("Your versions", 14), glue(), NexButton("All versions", compact = true) { openScreen("versions") }))
            add(spacer(12))
            versionRow.alignmentX = Component.LEFT_ALIGNMENT
            versionRow.maximumSize = Dimension(Int.MAX_VALUE, 118)
            add(versionRow)
        }

        val consoleCard = Card(16, Palette.surface, Palette.border, 12).apply {
            add(
                horizontal(
                    subheading("Console", 13),
                    glue(),
                    NexButton("Logs", compact = true) { openScreen("logs") },
                    NexButton("Clear", compact = true) { console.text = "" }
                )
            )
            add(spacer(8))
            val scroll = scroll(console)
            scroll.maximumSize = Dimension(Int.MAX_VALUE, 120)
            scroll.preferredSize = Dimension(600, 110)
            scroll.alignmentX = Component.LEFT_ALIGNMENT
            add(scroll)
        }

        val content = JPanel().apply {
            isOpaque = false
            layout = BoxLayout(this, BoxLayout.Y_AXIS)
            listOf(hero, spacer(14), stats, spacer(14), versionsCard, spacer(14), consoleCard).forEach {
                it.alignmentX = Component.LEFT_ALIGNMENT
                add(it)
            }
            add(Box.createVerticalGlue())
        }

        add(scroll(content), BorderLayout.CENTER)
        app.onChange { refresh() }
    }

    private fun cardValue(text: String): JLabel = JLabel(text).apply {
        font = font(17, Font.BOLD)
        foreground = Palette.text
    }

    private fun statCard(title: String, value: JLabel, hint: String, open: () -> Unit): JComponent = Card(14, Palette.surface, Palette.border, 16).apply {
        maximumSize = Dimension(Int.MAX_VALUE, 104)
        add(caption(title))
        add(spacer(4))
        value.alignmentX = Component.LEFT_ALIGNMENT
        add(value)
        add(spacer(4))
        add(caption(hint, Palette.muted, 11))
        cursor = java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR)
        addMouseListener(object : java.awt.event.MouseAdapter() {
            override fun mouseClicked(e: java.awt.event.MouseEvent) = open()
        })
    }

    override fun refresh() {
        val all = app.instanceList()
        val current = app.currentInstance()
        val account = app.account()
        val java = app.javaRuntimes().firstOrNull()

        accountValue.text = account?.name ?: "Offline"
        accountValue.foreground = if (account == null) Palette.muted else Palette.accent
        javaValue.text = java?.let { "Java ${it.major}" } ?: "Not found"
        javaValue.foreground = if (java == null) Palette.warning else Palette.text
        downloadValue.text = app.downloads.active().toString()

        if (current == null) {
            heroTitle.text = "No version yet"
            heroSub.text = "Open Versions, download Minecraft, then launch it from here."
            heroPill.text = "SETUP"
            heroPill.foreground = Palette.warning
            launchButton.isEnabled = false
            launchStatus.text = "Nothing installed"
            memoryValue.text = "—"
            filesValue.text = "—"
        } else {
            heroTitle.text = "Minecraft ${current.baseVersion}"
            heroSub.text = buildString {
                append(current.name)
                current.loader?.let { append("  ·  ${it.replaceFirstChar { c -> c.uppercase() }} ${current.loaderVersion ?: ""}".trimEnd()) }
                append("  ·  ${current.memoryMb} MB")
            }
            val installed = app.installer.localMeta(current.versionId) != null
            heroPill.text = if (installed) "READY" else "NOT INSTALLED"
            heroPill.foreground = if (installed) Palette.accent else Palette.warning
            launchButton.isEnabled = installed
            launchStatus.text = when {
                !installed -> "This version is not on disk yet"
                account == null -> "Offline mode — sign in for servers"
                else -> "Signed in as ${account.name}"
            }
            memoryValue.text = "${current.memoryMb} MB"
            filesValue.text = if (installed) "Ready" else "Missing"
            filesValue.foreground = if (installed) Palette.text else Palette.warning
        }

        rebuildVersions(all, current)
        accountValue.repaint()
    }

    private fun rebuildVersions(all: List<Instance>, current: Instance?) {
        versionRow.removeAll()
        val shown = all.take(3)
        if (shown.isEmpty()) {
            versionRow.add(
                JPanel(BorderLayout()).apply {
                    isOpaque = false
                    add(caption("No version installed. Open Versions and download one."), BorderLayout.WEST)
                }
            )
        } else {
            shown.forEach { instance -> versionRow.add(versionTile(instance, instance.name == current?.name)) }
        }
        if (shown.size in 1..2) {
            repeat(3 - shown.size) { versionRow.add(JPanel().apply { isOpaque = false }) }
        }
        versionRow.revalidate()
        versionRow.repaint()
    }

    private fun versionTile(instance: Instance, selected: Boolean): JComponent = JPanel(BorderLayout()).apply {
        isOpaque = false
        val card = Card(12, if (selected) Palette.accentSoft else Palette.surfaceHigh, if (selected) Palette.accent else Palette.border, 14).apply {
            maximumSize = Dimension(Int.MAX_VALUE, 104)
            add(
                JLabel("Minecraft ${instance.baseVersion}").apply {
                    font = font(15, Font.BOLD)
                    foreground = Palette.text
                }
            )
            add(spacer(2))
            add(caption(instance.name, Palette.muted, 11))
            add(spacer(8))
            add(
                horizontal(
                    NexButton("Play", primary = true, compact = true) {
                        app.select(instance.name)
                        play()
                    },
                    NexButton("Open", compact = true) { app.openFolder(app.instances.pathsFor(instance.name).root) }
                )
            )
        }
        add(card, BorderLayout.CENTER)
    }

    private fun play() {
        val instance = app.currentInstance() ?: return
        launchButton.isEnabled = false
        progress.isVisible = true
        progress.isIndeterminate = true
        launchStatus.text = "Starting ${instance.name}…"
        launchStatus.foreground = Palette.accent
        append("Launching ${instance.name} (${instance.versionId})")
        background(
            work = {
                app.play(instance, onLine = { line -> SwingUtilities.invokeLater { append(line) } }, onDone = {})
            },
            done = { result ->
                progress.isVisible = false
                progress.isIndeterminate = false
                launchButton.isEnabled = true
                result.onSuccess { report -> reportSummary(report) }
                result.onFailure { error ->
                    launchStatus.text = "Launch failed: ${error.message}"
                    launchStatus.foreground = Palette.danger
                    append("error: ${error.message}")
                }
            }
        )
    }

    private fun reportSummary(result: LaunchResult) {
        if (result.exitCode == 0 && result.crashReport == null) {
            launchStatus.text = "Game closed after ${"%.1f".format(result.seconds)}s"
            launchStatus.foreground = Palette.muted
            append("Game exited cleanly (${"%.1f".format(result.seconds)}s). Log: ${result.logFile}")
        } else {
            launchStatus.text = "The game stopped with code ${result.exitCode}"
            launchStatus.foreground = Palette.danger
            append("exit code ${result.exitCode} after ${"%.1f".format(result.seconds)}s")
            result.crashReport?.let { append("Crash report: $it") }
            result.crashLines.take(6).forEach { append("  $it") }
        }
    }

    private fun append(line: String) {
        console.append(if (console.text.isEmpty()) line else "\n$line")
        console.caretPosition = console.document.length
    }
}

/** Base class for the screens inside the window. */
abstract class Screen(val app: LauncherState) : JPanel(BorderLayout()) {
    abstract fun refresh()
}
