package com.nexlauncher.pc.ui

import com.nexlauncher.pc.installer.ContentKind
import com.nexlauncher.pc.util.VersionInfo
import java.awt.BorderLayout
import java.awt.CardLayout
import java.awt.Component
import java.awt.Dimension
import java.awt.Font
import javax.swing.Box
import javax.swing.BoxLayout
import javax.swing.JFrame
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.UIManager
import javax.swing.border.EmptyBorder

/**
 * The inside of the window: a narrow icon rail on the left, a top bar with the account and
 * the download count, and one screen at a time.
 *
 * It is a plain panel, not a frame, so the preview renderer can paint it without a display.
 */
class LauncherBody(val state: LauncherState) : JPanel(BorderLayout()) {

    private class Section(val key: String, val label: String, val glyph: Glyph, val group: Int)

    private val sections = listOf(
        Section("home", "Home", Glyph.HOME, 1),
        Section("play", "Play", Glyph.PLAY, 1),
        Section("versions", "Versions", Glyph.VERSIONS, 1),
        Section("mods", "Mods", Glyph.MODS, 2),
        Section("modpacks", "Modpacks", Glyph.MODPACKS, 2),
        Section("resourcepacks", "Resource Packs", Glyph.PACKS, 2),
        Section("shaders", "Shaders", Glyph.SHADERS, 2),
        Section("worlds", "Worlds", Glyph.WORLDS, 2),
        Section("cosmetics", "Cosmetics", Glyph.COSMETICS, 3),
        Section("wardrobe", "Wardrobe", Glyph.WARDROBE, 3),
        Section("accounts", "Accounts", Glyph.ACCOUNT, 3),
        Section("downloads", "Downloads", Glyph.DOWNLOADS, 4),
        Section("settings", "Settings", Glyph.SETTINGS, 4)
    )

    private val cards = JPanel(CardLayout())
    private val screens = LinkedHashMap<String, Screen>()
    private val railButtons = LinkedHashMap<String, RailButton>()
    private val pageTitle = JLabel("Home").apply {
        font = font(16, Font.BOLD)
        foreground = Palette.text
    }
    val accountChip = AccountChip { show("accounts") }
    private val downloadPill = Pill("Downloads", Palette.muted)

    init {
        isOpaque = true
        background = Palette.background

        val open: (String) -> Unit = { show(it) }
        screens["home"] = HomePanel(state, open)
        screens["play"] = PlayPanel(state, open)
        screens["versions"] = VersionsPanel(state, open)
        screens["mods"] = ContentPanel(state, ContentKind.MOD, open)
        screens["modpacks"] = ContentPanel(state, ContentKind.MODPACK, open)
        screens["resourcepacks"] = ContentPanel(state, ContentKind.RESOURCE_PACK, open)
        screens["shaders"] = ContentPanel(state, ContentKind.SHADER, open)
        screens["worlds"] = WorldsPanel(state)
        screens["cosmetics"] = CosmeticsPanel(state, open)
        screens["wardrobe"] = WardrobePanel(state, open)
        screens["accounts"] = AccountsPanel(state)
        screens["downloads"] = DownloadsPanel(state)
        screens["settings"] = SettingsPanel(state)
        screens["logs"] = LogsPanel(state)

        cards.isOpaque = true
        cards.background = Palette.background
        screens.forEach { (name, panel) ->
            panel.isOpaque = true
            panel.background = Palette.background
            cards.add(panel, name)
        }

        val rail = JPanel().apply {
            isOpaque = true
            background = Palette.rail
            layout = BoxLayout(this, BoxLayout.Y_AXIS)
            border = EmptyBorder(14, 8, 12, 8)
            preferredSize = Dimension(68, 0)
            minimumSize = Dimension(68, 0)
            add(
                JPanel(BorderLayout()).apply {
                    isOpaque = false
                    maximumSize = Dimension(52, 40)
                    alignmentX = Component.CENTER_ALIGNMENT
                    add(logoMark(30), BorderLayout.CENTER)
                }
            )
            add(Box.createVerticalStrut(12))
            var group = sections.first().group
            sections.forEach { section ->
                if (section.group != group) {
                    add(railGap())
                    group = section.group
                }
                val button = RailButton(section.glyph, section.label) { show(section.key) }
                railButtons[section.key] = button
                add(button)
                add(Box.createVerticalStrut(2))
            }
            add(Box.createVerticalGlue())
            add(
                JPanel(BorderLayout()).apply {
                    isOpaque = false
                    maximumSize = Dimension(52, 20)
                    alignmentX = Component.CENTER_ALIGNMENT
                    add(caption("v${VersionInfo.version}", Palette.muted, 10), BorderLayout.CENTER)
                }
            )
        }

        val topBar = JPanel(BorderLayout()).apply {
            isOpaque = true
            background = Palette.background
            border = EmptyBorder(10, 26, 10, 22)
            preferredSize = Dimension(0, 58)
            add(
                JPanel().apply {
                    isOpaque = false
                    layout = BoxLayout(this, BoxLayout.X_AXIS)
                    pageTitle.alignmentY = Component.CENTER_ALIGNMENT
                    add(pageTitle)
                },
                BorderLayout.WEST
            )
            add(
                JPanel().apply {
                    isOpaque = false
                    layout = BoxLayout(this, BoxLayout.X_AXIS)
                    add(downloadPill)
                    add(Box.createHorizontalStrut(8))
                    add(NexButton("Logs", compact = true) { show("logs") })
                    add(Box.createHorizontalStrut(10))
                    add(accountChip)
                },
                BorderLayout.EAST
            )
        }

        add(rail, BorderLayout.WEST)
        add(
            JPanel(BorderLayout()).apply {
                isOpaque = true
                background = Palette.background
                add(topBar, BorderLayout.NORTH)
                add(cards, BorderLayout.CENTER)
            },
            BorderLayout.CENTER
        )

        state.onChange { updateStatus() }
        updateStatus()
        show("home")
    }

    fun show(name: String) {
        railButtons.forEach { (key, button) -> button.active = key == name }
        (cards.layout as CardLayout).show(cards, name)
        pageTitle.text = sections.firstOrNull { it.key == name }?.label
            ?: name.replaceFirstChar { it.uppercase() }
        screens[name]?.refresh()
    }

    fun updateStatus() {
        val account = state.account()
        accountChip.playerName = account?.name ?: "Offline"
        accountChip.signedIn = account != null
        val active = state.downloads.active()
        downloadPill.text = if (active > 0) "$active downloading" else "Downloads"
        downloadPill.foreground = if (active > 0) Palette.accent else Palette.muted
    }
}

/**
 * The window: a custom title bar, [LauncherBody] and a status bar.
 *
 * The frame has no platform decoration. [TitleBar] draws the title bar and
 * [installResize] adds edge resizing, so the whole window is dark, like the content.
 */
class LauncherFrame(val state: LauncherState) : JFrame("NexLauncher") {

    private val body = LauncherBody(state)
    private val javaStatus = caption("Java: checking…")
    private val accountStatus = caption("Account: offline")
    private val versionStatus = caption("v${VersionInfo.version}")

    init {
        defaultCloseOperation = EXIT_ON_CLOSE
        setUndecorated(true)
        minimumSize = Dimension(1140, 780)
        size = Dimension(1300, 860)
        setLocationRelativeTo(null)
        background = Palette.background

        val statusBar = JPanel().apply {
            isOpaque = true
            background = Palette.rail
            layout = BoxLayout(this, BoxLayout.X_AXIS)
            border = EmptyBorder(6, 24, 6, 20)
            preferredSize = Dimension(0, 28)
            add(caption("Home: ${state.paths.home}", Palette.muted, 11))
            add(Box.createHorizontalGlue())
            add(javaStatus)
            add(Box.createHorizontalStrut(16))
            add(accountStatus)
            add(Box.createHorizontalStrut(16))
            add(versionStatus)
        }

        contentPane.layout = BorderLayout()
        add(TitleBar(this), BorderLayout.NORTH)
        add(body, BorderLayout.CENTER)
        add(statusBar, BorderLayout.SOUTH)

        installResize(this)
        state.onChange { updateStatus() }
        updateStatus()
    }

    fun show(name: String) = body.show(name)

    private fun updateStatus() {
        val runtime = runCatching { state.javaRuntimes().firstOrNull() }.getOrNull()
        javaStatus.text = runtime?.let { "Java ${it.major} · ${it.vmVendor}" } ?: "Java: not found"
        javaStatus.foreground = if (runtime == null) Palette.warning else Palette.muted

        val account = state.account()
        accountStatus.text = account?.let { "Account: ${it.name}" } ?: "Account: offline"
        versionStatus.text = "v${VersionInfo.version}"
        body.updateStatus()
    }

    companion object {
        /** Applies a neutral look so the custom components are not doubled by the OS LAF. */
        fun installLook() {
            System.setProperty("awt.useSystemAAFontSettings", "on")
            System.setProperty("swing.aatext", "true")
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
    LauncherFrame.installLook()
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
