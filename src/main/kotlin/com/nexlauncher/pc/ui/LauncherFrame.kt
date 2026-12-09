package com.nexlauncher.pc.ui

import com.nexlauncher.pc.util.VersionInfo
import java.awt.BasicStroke
import java.awt.BorderLayout
import java.awt.CardLayout
import java.awt.Cursor
import java.awt.Dimension
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import javax.swing.Box
import javax.swing.BoxLayout
import javax.swing.JButton
import javax.swing.JFrame
import javax.swing.JPanel
import javax.swing.UIManager
import javax.swing.border.EmptyBorder

/**
 * The window: a fixed sidebar, one screen at a time and a status bar that always shows
 * the Java runtime, the account and the installed version.
 */
class LauncherFrame(val state: LauncherState) : JFrame("NexLauncher — Minecraft: Java Edition") {

    private val cards = JPanel(CardLayout())
    private val nav = LinkedHashMap<String, NavButton>()
    private val screens = LinkedHashMap<String, Screen>()
    private val javaStatus = caption("Java: checking…")
    private val accountStatus = caption("Account: offline")
    private val versionStatus = caption("v${VersionInfo.version}")

    init {
        defaultCloseOperation = EXIT_ON_CLOSE
        minimumSize = Dimension(1024, 680)
        size = Dimension(1200, 800)
        setLocationRelativeTo(null)
        contentPane.background = Palette.background

        val open: (String) -> Unit = { name -> show(name) }
        screens["home"] = HomePanel(state, open)
        screens["versions"] = VersionsPanel(state, open)
        screens["instances"] = InstancesPanel(state)
        screens["installer"] = InstallerPanel(state)
        screens["accounts"] = AccountsPanel(state)
        screens["settings"] = SettingsPanel(state)
        screens["logs"] = LogsPanel(state)

        cards.isOpaque = true
        cards.background = Palette.background
        screens.forEach { (name, panel) ->
            panel.isOpaque = true
            panel.background = Palette.background
            cards.add(panel, name)
        }

        val sidebar = JPanel().apply {
            isOpaque = true
            background = Palette.surface
            layout = BoxLayout(this, BoxLayout.Y_AXIS)
            border = EmptyBorder(22, 14, 18, 14)
            preferredSize = Dimension(212, 0)
            add(horizontal(logoMark(34), subheading("NexLauncher", 16)))
            add(spacer(6))
            add(padded(caption("Minecraft: Java Edition")))
            add(spacer(22))
            listOf(
                "home" to "Home",
                "versions" to "Versions",
                "instances" to "Instances",
                "installer" to "Installer",
                "accounts" to "Accounts",
                "logs" to "Logs",
                "settings" to "Settings"
            ).forEach { (key, label) ->
                val button = NavButton(label) { show(key) }
                nav[key] = button
                add(button)
                add(Box.createVerticalStrut(4))
            }
            add(Box.createVerticalGlue())
            add(padded(caption("Engine and window are one program. Every command in the console is the same engine.")))
        }

        val statusBar = JPanel().apply {
            isOpaque = true
            background = Palette.surface
            layout = BoxLayout(this, BoxLayout.X_AXIS)
            border = EmptyBorder(8, 16, 8, 16)
            add(caption("Home: ${state.paths.home}", Palette.muted, 11))
            add(Box.createHorizontalGlue())
            add(javaStatus)
            add(Box.createHorizontalStrut(16))
            add(accountStatus)
            add(Box.createHorizontalStrut(16))
            add(versionStatus)
        }

        add(sidebar, BorderLayout.WEST)
        add(cards, BorderLayout.CENTER)
        add(statusBar, BorderLayout.SOUTH)

        state.onChange { updateStatus() }
        updateStatus()
        show("home")
    }

    private fun padded(component: javax.swing.JComponent): javax.swing.JComponent = JPanel().apply {
        isOpaque = false
        layout = BorderLayout()
        border = EmptyBorder(0, 8, 0, 8)
        add(component)
    }

    fun show(name: String) {
        nav.forEach { (key, button) -> button.active = key == name }
        (cards.layout as CardLayout).show(cards, name)
        screens[name]?.refresh()
    }

    private fun updateStatus() {
        val runtime = runCatching { state.javaRuntimes().firstOrNull() }.getOrNull()
        javaStatus.text = runtime?.let { "Java ${it.major} · ${it.vmVendor}" } ?: "Java: not found"
        javaStatus.foreground = if (runtime == null) Palette.warning else Palette.muted
        accountStatus.text = state.account()?.let { "Account: ${it.name}" } ?: "Account: offline"
        versionStatus.text = "v${VersionInfo.version}"
    }

    private class NavButton(label: String, onClick: () -> Unit) : JButton(label) {
        var active: Boolean = false
            set(value) {
                field = value
                foreground = if (value) Palette.accent else Palette.muted
                repaint()
            }
        private var hover = false

        init {
            isOpaque = false
            isContentAreaFilled = false
            isBorderPainted = false
            isFocusPainted = false
            font = font(13, java.awt.Font.BOLD)
            foreground = Palette.muted
            horizontalAlignment = LEFT
            cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
            border = EmptyBorder(10, 14, 10, 14)
            maximumSize = Dimension(Int.MAX_VALUE, 38)
            alignmentX = LEFT_ALIGNMENT
            addActionListener { onClick() }
            addMouseListener(object : MouseAdapter() {
                override fun mouseEntered(e: MouseEvent) {
                    hover = true
                    repaint()
                }

                override fun mouseExited(e: MouseEvent) {
                    hover = false
                    repaint()
                }
            })
        }

        override fun paintComponent(g: Graphics) {
            val g2 = g.create() as Graphics2D
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            if (active || hover) {
                g2.color = if (active) Palette.surfaceHigh.brighter() else Palette.surfaceHigh
                g2.fillRoundRect(0, 0, width, height, 10, 10)
            }
            if (active) {
                g2.color = Palette.accent
                g2.stroke = BasicStroke(2.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
                g2.drawLine(0, height / 2 - 8, 0, height / 2 + 8)
            }
            g2.dispose()
            super.paintComponent(g)
        }
    }

    companion object {
        /** Applies a neutral look so the custom components are not doubled by the OS LAF. */
        fun installLook() {
            System.setProperty("awt.useSystemAAFontSettings", "on")
            System.setProperty("swing.aatext", "true")
            // Nimbus reads these when the LAF installs, so set them first.
            UIManager.put("nimbusBase", Palette.surfaceHigh)
            UIManager.put("nimbusBlueGrey", Palette.border)
            UIManager.put("nimbusLightBackground", Palette.surfaceHigh)
            UIManager.put("control", Palette.surfaceHigh)
            UIManager.put("info", Palette.surface)
            UIManager.put("text", Palette.text)
            UIManager.put("nimbusSelectionBackground", Palette.border)
            UIManager.put("nimbusSelection", Palette.border)
            UIManager.put("nimbusSelectedText", Palette.text)
            UIManager.put("nimbusFocus", Palette.accent)
            UIManager.put("nimbusBorder", Palette.border)
            runCatching { UIManager.setLookAndFeel("javax.swing.plaf.nimbus.NimbusLookAndFeel") }
            UIManager.put("Label.foreground", Palette.text)
            UIManager.put("Label.font", font(13))
            UIManager.put("Panel.background", Palette.background)
            UIManager.put("OptionPane.background", Palette.surface)
            UIManager.put("OptionPane.messageForeground", Palette.text)
            UIManager.put("OptionPane.messageFont", font(13))
            UIManager.put("Button.font", font(13))
            UIManager.put("CheckBox.font", font(13))
            UIManager.put("CheckBox.foreground", Palette.text)
            UIManager.put("ComboBox.font", font(13))
            UIManager.put("Spinner.font", font(13))
            UIManager.put("TextField.font", font(13))
            UIManager.put("TextArea.font", font(12))
            UIManager.put("List.background", Palette.surface)
            UIManager.put("List.foreground", Palette.text)
            UIManager.put("Viewport.background", Palette.surface)
            UIManager.put("ScrollPane.background", Palette.surface)
        }
    }
}

/** Starts the desktop window. Called when NexLauncher runs without a CLI command. */
fun launchGui() {
    com.nexlauncher.pc.ui.LauncherFrame.installLook()
    javax.swing.SwingUtilities.invokeLater {
        try {
            LauncherFrame(LauncherState()).isVisible = true
        } catch (error: Throwable) {
            javax.swing.JOptionPane.showMessageDialog(
                null,
                "NexLauncher could not open its window:\n${error.message}",
                "NexLauncher",
                javax.swing.JOptionPane.ERROR_MESSAGE
            )
            error.printStackTrace()
        }
    }
}
