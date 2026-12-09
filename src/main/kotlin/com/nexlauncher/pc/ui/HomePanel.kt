package com.nexlauncher.pc.ui

import com.nexlauncher.pc.instances.Instance
import com.nexlauncher.pc.mc.LaunchResult
import java.awt.BorderLayout
import java.awt.Dimension
import javax.swing.Box
import javax.swing.BoxLayout
import javax.swing.JPanel
import javax.swing.JTextArea
import javax.swing.SwingUtilities
import javax.swing.border.EmptyBorder

/** Landing screen: one obvious Play button, then the state of the things it needs. */
class HomePanel(app: LauncherState, private val openScreen: (String) -> Unit) : Screen(app) {

    private val instanceCombo = combo(listOf<String>())
    private val metaLabel = caption("No instance yet")
    private val memoryValue = statValue()
    private val javaValue = statValue()
    private val filesValue = statValue()
    private val statusLabel = caption("Ready")
    private val progress = progressBar().apply { isVisible = false }
    private val playButton = NexButton("Play", primary = true) { play() }
    private val console = JTextArea(6, 40).apply {
        isEditable = false
        font = font(11)
        background = Palette.surfaceHigh
        foreground = Palette.muted
        border = EmptyBorder(8, 10, 8, 10)
        lineWrap = true
        wrapStyleWord = true
    }

    init {
        background = Palette.background
        border = EmptyBorder(24, 28, 24, 28)

        val header = JPanel().apply {
            isOpaque = false
            layout = BoxLayout(this, BoxLayout.X_AXIS)
            add(logoMark(40))
            add(Box.createHorizontalStrut(12))
            add(vertical(heading("NexLauncher", 22), caption("Minecraft: Java Edition launcher for Windows")))
            add(Box.createHorizontalGlue())
            add(NexButton("Versions") { openScreen("versions") })
            add(Box.createHorizontalStrut(8))
            add(NexButton("Settings") { openScreen("settings") })
        }

        val hero = Card(18, Palette.surfaceHigh, Palette.border, 22).apply {
            add(caption("PLAY"))
            add(spacer(6))
            instanceCombo.maximumSize = Dimension(460, 32)
            instanceCombo.alignmentX = LEFT_ALIGNMENT
            add(instanceCombo)
            add(spacer(6))
            metaLabel.alignmentX = LEFT_ALIGNMENT
            add(metaLabel)
            add(spacer(16))
            add(javax.swing.JPanel(java.awt.GridLayout(1, 3, 24, 0)).apply {
                isOpaque = false
                add(stat("MEMORY", memoryValue))
                add(stat("JAVA", javaValue))
                add(stat("GAME FILES", filesValue))
                alignmentX = java.awt.Component.LEFT_ALIGNMENT
                maximumSize = Dimension(520, 44)
            })
            add(spacer(18))
            playButton.alignmentX = LEFT_ALIGNMENT
            playButton.preferredSize = Dimension(220, 42)
            playButton.maximumSize = Dimension(220, 42)
            add(playButton)
            add(spacer(10))
            statusLabel.alignmentX = LEFT_ALIGNMENT
            add(statusLabel)
            add(spacer(6))
            progress.alignmentX = LEFT_ALIGNMENT
            add(progress)
        }

        val consoleCard = Card(16, Palette.surface, Palette.border, 12).apply {
            add(horizontal(subheading("Console", 13), NexButton("Clear", compact = true) { console.text = "" }))
            add(spacer(8))
            console.alignmentX = LEFT_ALIGNMENT
            val consoleScroll = scroll(console)
            consoleScroll.maximumSize = Dimension(Int.MAX_VALUE, 170)
            consoleScroll.preferredSize = Dimension(600, 150)
            add(consoleScroll)
        }

        consoleCard.maximumSize = Dimension(Int.MAX_VALUE, 240)
        val left = JPanel().apply {
            isOpaque = false
            layout = BoxLayout(this, BoxLayout.Y_AXIS)
            add(hero)
            add(spacer(14))
            add(consoleCard)
            add(Box.createVerticalGlue())
        }

        add(header, BorderLayout.NORTH)
        add(left, BorderLayout.CENTER)

        instanceCombo.addActionListener {
            val name = instanceCombo.selectedItem as? String
            if (name != null && name != app.selectedInstance) {
                app.select(name)
                refresh()
            }
        }
        app.onChange { refresh() }
    }

    private fun statValue() = caption("—", Palette.text, 14)

    private fun stat(title: String, value: javax.swing.JLabel): javax.swing.JPanel = javax.swing.JPanel().apply {
        isOpaque = false
        layout = BoxLayout(this, BoxLayout.Y_AXIS)
        alignmentX = java.awt.Component.LEFT_ALIGNMENT
        add(caption(title, Palette.muted, 10))
        add(value)
    }

    override fun refresh() {
        val all = app.instanceList()
        val current = app.currentInstance()

        val names = all.map { it.name }
        val currentItems = (0 until instanceCombo.itemCount).map { instanceCombo.getItemAt(it) }
        if (currentItems != names) {
            val previous = instanceCombo.selectedItem as? String
            instanceCombo.removeAllItems()
            names.forEach { instanceCombo.addItem(it) }
            if (previous in names) instanceCombo.selectedItem = previous
        }
        if (current != null && instanceCombo.selectedItem != current.name) instanceCombo.selectedItem = current.name

        val account = app.account()
        if (current == null) {
            metaLabel.text = "No instance yet. Install a version, then create one."
            memoryValue.text = "—"
            filesValue.text = "—"
            javaValue.text = app.javaRuntimes().firstOrNull()?.let { "Java ${it.major}" } ?: "Not found"
            playButton.isEnabled = false
            statusLabel.text = "Start with Versions → install a release."
            statusLabel.foreground = Palette.muted
        } else {
            metaLabel.text = describe(current)
            memoryValue.text = "${current.memoryMb} MB"
            filesValue.text = if (app.installer.localMeta(current.versionId) == null) "Not installed" else "Ready"
            javaValue.text = app.javaRuntimes().firstOrNull()?.let { "Java ${it.major}" } ?: "Not found"
            playButton.isEnabled = true
            statusLabel.text = if (account == null) {
                "Offline mode. Sign in on the Accounts screen for online play."
            } else {
                "Signed in as ${account.name}."
            }
            statusLabel.foreground = Palette.muted
        }
    }

    private fun describe(instance: Instance): String = buildString {
        append("Minecraft ${instance.baseVersion}")
        instance.loader?.let { append("  ·  $it ${instance.loaderVersion ?: ""}".trimEnd()) }
        instance.lastPlayed?.let { append("  ·  last played ${it.take(16).replace('T', ' ')}") }
    }

    private fun play() {
        val instance = app.currentInstance() ?: return
        playButton.isEnabled = false
        progress.isVisible = true
        progress.isIndeterminate = true
        statusLabel.text = "Starting ${instance.name}…"
        statusLabel.foreground = Palette.accent
        append("Launching ${instance.name} (${instance.versionId})")
        background(
            work = {
                app.play(instance, onLine = { line -> SwingUtilities.invokeLater { append(line) } }, onDone = {})
            },
            done = { result ->
                progress.isVisible = false
                progress.isIndeterminate = false
                playButton.isEnabled = true
                result.onSuccess { report -> reportSummary(report) }
                result.onFailure { error ->
                    statusLabel.text = "Launch failed: ${error.message}"
                    statusLabel.foreground = Palette.danger
                    append("error: ${error.message}")
                }
            }
        )
    }

    private fun reportSummary(result: LaunchResult) {
        when {
            result.exitCode == 0 && result.crashReport == null -> {
                statusLabel.text = "Game closed after ${"%.1f".format(result.seconds)}s."
                statusLabel.foreground = Palette.muted
                append("Game exited cleanly (${"%.1f".format(result.seconds)}s). Log: ${result.logFile}")
            }
            else -> {
                statusLabel.text = "The game stopped with code ${result.exitCode}."
                statusLabel.foreground = Palette.danger
                append("exit code ${result.exitCode} after ${"%.1f".format(result.seconds)}s")
                result.crashReport?.let { append("Crash report: $it") }
                result.crashLines.take(6).forEach { append("  $it") }
            }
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
