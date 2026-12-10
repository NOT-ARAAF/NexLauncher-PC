package com.nexlauncher.pc.ui

import com.nexlauncher.pc.installer.ContentKind
import com.nexlauncher.pc.util.LauncherPaths
import java.awt.Component
import java.awt.Container
import java.awt.Dimension
import java.awt.Graphics2D
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import javax.swing.JComponent
import javax.swing.JPanel
import javax.swing.SwingUtilities

/**
 * Renders every screen to a PNG without a display.
 *
 * This is how the screenshots in `docs/screenshots` are made: the real panels are laid
 * out and painted, so a screenshot cannot drift away from the code. Run it on a build
 * machine with:
 *
 * `java -Djava.awt.headless=true -cp <jar> com.nexlauncher.pc.ui.PreviewKt /out/dir`
 */
object Preview {

    @JvmStatic
    fun main(args: Array<String>) {
        val out = File(args.firstOrNull() ?: "build/ui-preview")
        out.mkdirs()
        val home = File(out, "home").apply { mkdirs() }
        val state = LauncherState(LauncherPaths(home.toPath()))
        state.paths.createAll()
        LauncherFrame.installLook()
        SwingUtilities.invokeAndWait {
            val open: (String) -> Unit = {}
            val screens = linkedMapOf<String, Screen>(
                "home" to HomePanel(state, open),
                "play" to PlayPanel(state, open),
                "versions" to VersionsPanel(state, open),
                "mods" to ContentPanel(state, ContentKind.MOD, open),
                "modpacks" to ContentPanel(state, ContentKind.MODPACK, open),
                "resourcepacks" to ContentPanel(state, ContentKind.RESOURCE_PACK, open),
                "shaders" to ContentPanel(state, ContentKind.SHADER, open),
                "worlds" to WorldsPanel(state),
                "cosmetics" to CosmeticsPanel(state, open),
                "wardrobe" to WardrobePanel(state, open),
                "accounts" to AccountsPanel(state),
                "downloads" to DownloadsPanel(state),
                "settings" to SettingsPanel(state),
                "logs" to LogsPanel(state)
            )
            screens.forEach { (name, panel) ->
                runCatching { panel.refresh() }
                val file = File(out, "$name.png")
                ImageIO.write(render(panel), "png", file)
                println("wrote ${file.path}")
            }

            // The whole window inside the frame: rail, top bar and the home screen.
            val body = LauncherBody(state)
            val window = File(out, "window-home.png")
            ImageIO.write(render(body, 1232, 780), "png", window)
            println("wrote ${window.path}")
        }
        kotlin.system.exitProcess(0)
    }

    private fun render(panel: JComponent, width: Int = 1232, height: Int = 740): BufferedImage {
        val host = JPanel().apply {
            background = Palette.background
            layout = java.awt.BorderLayout()
            add(panel, java.awt.BorderLayout.CENTER)
            size = Dimension(width, height)
        }
        panel.preferredSize = Dimension(width, height)
        host.setSize(width, height)
        layoutTree(host)
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        val g: Graphics2D = image.createGraphics()
        g.color = Palette.background
        g.fillRect(0, 0, width, height)
        host.paint(g)
        g.dispose()
        return image
    }

    private fun layoutTree(component: Component) {
        if (component is Container) {
            component.doLayout()
            component.components.filterNotNull().forEach { layoutTree(it) }
        }
    }
}
