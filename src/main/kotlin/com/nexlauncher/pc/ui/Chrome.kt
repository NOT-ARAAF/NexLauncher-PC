package com.nexlauncher.pc.ui

import java.awt.BasicStroke
import java.awt.BorderLayout
import java.awt.Color
import java.awt.Component
import java.awt.Cursor
import java.awt.Dimension
import java.awt.Font
import java.awt.GradientPaint
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.Point
import java.awt.RadialGradientPaint
import java.awt.RenderingHints
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.geom.Path2D
import java.awt.geom.RoundRectangle2D
import java.util.Random
import javax.swing.Box
import javax.swing.BoxLayout
import javax.swing.JComponent
import javax.swing.JLabel
import javax.swing.JPanel
import javax.swing.border.EmptyBorder

/**
 * The parts of the launcher window that are not a screen: the icon rail, the account chip
 * and the hero banner. Every icon is drawn on one 24-unit grid, so the rail stays even
 * without shipping an icon font or image files.
 */
enum class Glyph {
    HOME, PLAY, VERSIONS, MODS, MODPACKS, PACKS, SHADERS, WORLDS, COSMETICS, WARDROBE, ACCOUNT, DOWNLOADS, SETTINGS
}

object Glyphs {

    fun paint(g: Graphics, glyph: Glyph, size: Float, color: Color) {
        val g2 = g.create() as Graphics2D
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)
        g2.scale(size / 24.0, size / 24.0)
        g2.color = color
        g2.stroke = BasicStroke(1.7f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        when (glyph) {
            Glyph.HOME -> {
                g2.draw(line(3.5, 11.5, 12.0, 4.5, 20.5, 11.5))
                g2.draw(line(6.0, 10.5, 6.0, 20.0, 18.0, 20.0, 18.0, 10.5))
                g2.draw(line(10.4, 20.0, 10.4, 15.0, 13.6, 15.0, 13.6, 20.0))
            }
            Glyph.PLAY -> {
                val triangle = Path2D.Float()
                triangle.moveTo(8.2, 5.0)
                triangle.lineTo(19.4, 12.0)
                triangle.lineTo(8.2, 19.0)
                triangle.closePath()
                g2.fill(triangle)
            }
            Glyph.VERSIONS -> {
                g2.draw(line(4.0, 8.0, 16.0, 8.0, 16.0, 20.0, 4.0, 20.0, 4.0, 8.0))
                g2.draw(line(4.0, 8.0, 8.0, 4.0, 20.0, 4.0, 16.0, 8.0))
                g2.draw(line(16.0, 8.0, 20.0, 4.0, 20.0, 16.0, 16.0, 20.0))
            }
            Glyph.MODS -> {
                g2.drawRoundRect(4, 4, 7, 7, 2, 2)
                g2.drawRoundRect(13, 4, 7, 7, 2, 2)
                g2.drawRoundRect(4, 13, 7, 7, 2, 2)
                g2.drawRoundRect(13, 13, 7, 7, 2, 2)
            }
            Glyph.MODPACKS -> {
                for (offset in 0..2) {
                    val y = 5.0 + offset * 6.0
                    g2.draw(line(4.0, y, 12.0, y - 3.0, 20.0, y, 12.0, y + 3.0, 4.0, y))
                }
            }
            Glyph.PACKS -> {
                g2.drawRoundRect(5, 3, 14, 18, 3, 3)
                g2.draw(line(9.0, 3.0, 9.0, 21.0))
            }
            Glyph.SHADERS -> {
                g2.drawOval(7, 7, 10, 10)
                for (i in 0 until 8) {
                    val angle = Math.PI * 2 * i / 8.0
                    val cx = 12.0
                    val cy = 12.0
                    g2.draw(
                        line(
                            cx + Math.cos(angle) * 7.6, cy + Math.sin(angle) * 7.6,
                            cx + Math.cos(angle) * 10.2, cy + Math.sin(angle) * 10.2
                        )
                    )
                }
            }
            Glyph.WORLDS -> {
                g2.drawOval(4, 4, 16, 16)
                g2.draw(java.awt.geom.Ellipse2D.Float(8.5f, 4f, 7f, 16f))
                g2.draw(line(4.0, 12.0, 20.0, 12.0))
            }
            Glyph.COSMETICS -> {
                val star = Path2D.Float()
                star.moveTo(11.0, 3.0)
                star.quadTo(12.0, 10.0, 19.0, 11.0)
                star.quadTo(12.0, 12.0, 11.0, 19.0)
                star.quadTo(10.0, 12.0, 3.0, 11.0)
                star.quadTo(10.0, 10.0, 11.0, 3.0)
                star.closePath()
                g2.fill(star)
                g2.fill(java.awt.geom.Ellipse2D.Float(17.0f, 17.0f, 3.4f, 3.4f))
            }
            Glyph.WARDROBE -> {
                val shirt = Path2D.Float()
                shirt.moveTo(9.0, 4.0)
                shirt.lineTo(5.2, 5.8)
                shirt.lineTo(2.8, 9.8)
                shirt.lineTo(6.0, 11.8)
                shirt.lineTo(7.2, 10.0)
                shirt.lineTo(7.2, 20.5)
                shirt.lineTo(16.8, 20.5)
                shirt.lineTo(16.8, 10.0)
                shirt.lineTo(18.0, 11.8)
                shirt.lineTo(21.2, 9.8)
                shirt.lineTo(18.8, 5.8)
                shirt.lineTo(15.0, 4.0)
                shirt.lineTo(12.0, 6.4)
                shirt.closePath()
                g2.draw(shirt)
            }
            Glyph.ACCOUNT -> {
                g2.drawOval(8, 4, 8, 8)
                g2.draw(java.awt.geom.Arc2D.Float(4f, 13f, 16f, 14f, 0f, 180f, java.awt.geom.Arc2D.OPEN))
            }
            Glyph.DOWNLOADS -> {
                g2.draw(line(12.0, 3.5, 12.0, 14.5))
                g2.draw(line(8.0, 10.5, 12.0, 14.5, 16.0, 10.5))
                g2.draw(line(4.0, 16.5, 4.0, 20.0, 20.0, 20.0, 20.0, 16.5))
            }
            Glyph.SETTINGS -> {
                g2.drawOval(9, 9, 6, 6)
                for (i in 0 until 6) {
                    val angle = Math.PI * 2 * i / 6.0 - Math.PI / 2
                    g2.draw(
                        line(
                            12.0 + Math.cos(angle) * 6.6, 12.0 + Math.sin(angle) * 6.6,
                            12.0 + Math.cos(angle) * 9.2, 12.0 + Math.sin(angle) * 9.2
                        )
                    )
                }
            }
        }
        g2.dispose()
    }

    private fun line(vararg points: Double): Path2D.Float {
        val path = Path2D.Float()
        path.moveTo(points[0], points[1])
        var index = 2
        while (index + 1 < points.size) {
            path.lineTo(points[index], points[index + 1])
            index += 2
        }
        return path
    }
}

/** One icon in the rail. Shows its name as a tooltip, so the rail can stay narrow. */
class RailButton(
    private val glyph: Glyph,
    label: String,
    private val onClick: () -> Unit
) : JComponent() {

    var active: Boolean = false
        set(value) {
            field = value
            repaint()
        }

    private var hover = false

    init {
        toolTipText = label
        preferredSize = Dimension(46, 44)
        minimumSize = Dimension(46, 44)
        maximumSize = Dimension(46, 44)
        alignmentX = Component.CENTER_ALIGNMENT
        cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
        addMouseListener(object : MouseAdapter() {
            override fun mouseClicked(e: MouseEvent) = onClick()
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
            g2.color = if (active) Palette.surfaceHigh else Palette.surface
            g2.fillRoundRect(4, 3, width - 8, height - 6, 12, 12)
        }
        if (active) {
            g2.color = Palette.accent
            g2.fillRoundRect(0, height / 2 - 9, 3, 18, 3, 3)
        }
        Glyphs.paint(g2, glyph, 21f, if (active) Palette.accent else if (hover) Palette.text else Palette.muted)
        g2.dispose()
    }
}

/** A thin line between rail groups. */
fun railGap(): JComponent = object : JComponent() {
    init {
        preferredSize = Dimension(46, 13)
        maximumSize = Dimension(46, 13)
        minimumSize = Dimension(46, 13)
        alignmentX = Component.CENTER_ALIGNMENT
    }

    override fun paintComponent(g: Graphics) {
        val g2 = g.create() as Graphics2D
        g2.color = Palette.border
        g2.fillRect(12, height / 2, width - 24, 1)
        g2.dispose()
    }
}

/**
 * The account card in the top bar: a small head, the player name and a green dot when a
 * Microsoft account is signed in. Clicking it opens the Accounts screen.
 */
class AccountChip(private val onClick: () -> Unit) : JComponent() {

    var playerName: String = "Offline"
        set(value) {
            field = value
            repaint()
        }

    var signedIn: Boolean = false
        set(value) {
            field = value
            repaint()
        }

    init {
        preferredSize = Dimension(206, 38)
        minimumSize = Dimension(206, 38)
        maximumSize = Dimension(206, 38)
        cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
        toolTipText = "Accounts"
        addMouseListener(object : MouseAdapter() {
            override fun mouseClicked(e: MouseEvent) = onClick()
        })
    }

    override fun paintComponent(g: Graphics) {
        val g2 = g.create() as Graphics2D
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g2.color = Palette.surfaceHigh
        g2.fillRoundRect(0, 0, width - 1, height - 1, 12, 12)
        g2.color = Palette.border
        g2.drawRoundRect(0, 0, width - 2, height - 2, 12, 12)

        val head = 22
        val hx = 9
        val hy = (height - head) / 2
        g2.color = Color(0xB5, 0x8A, 0x6A)
        g2.fillRoundRect(hx, hy, head, head, 5, 5)
        g2.color = Color(0x3B, 0x2A, 0x1E)
        g2.fillRect(hx, hy, head, 6)
        g2.color = Color(0x1B, 0x1F, 0x27)
        g2.fillRect(hx + 5, hy + 10, 3, 3)
        g2.fillRect(hx + 14, hy + 10, 3, 3)
        g2.color = Color(0x8E, 0x6A, 0x4E)
        g2.fillRect(hx + 9, hy + 15, 4, 3)

        g2.font = font(12, Font.BOLD)
        g2.color = Palette.text
        val metrics = g2.fontMetrics
        val textY = (height + metrics.ascent - metrics.descent) / 2
        g2.drawString(ellipsis(playerName, g2, width - head - 46), hx + head + 9, textY)

        g2.color = if (signedIn) Palette.accent else Palette.muted
        g2.fillOval(width - 20, height / 2 - 4, 8, 8)
        g2.dispose()
    }

    private fun ellipsis(text: String, g2: Graphics2D, max: Int): String {
        if (g2.fontMetrics.stringWidth(text) <= max) return text
        var cut = text
        while (cut.isNotEmpty() && g2.fontMetrics.stringWidth("$cut…") > max) cut = cut.dropLast(1)
        return "$cut…"
    }
}

/**
 * The wide banner at the top of the home screen. It paints a dark space gradient with a
 * soft glow and a few stars; no image file is needed and nothing is downloaded.
 */
class HeroBanner : JPanel(BorderLayout()) {

    init {
        isOpaque = false
        border = EmptyBorder(26, 30, 26, 30)
    }

    override fun paintComponent(g: Graphics) {
        val g2 = g.create() as Graphics2D
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        val w = width - 1
        val h = height - 1
        val shape = RoundRectangle2D.Float(0f, 0f, w.toFloat(), h.toFloat(), 20f, 20f)
        g2.clip = shape
        g2.paint = GradientPaint(0f, 0f, Color(0x12, 0x2E, 0x3E), w.toFloat(), h.toFloat(), Color(0x0A, 0x0E, 0x17))
        g2.fillRect(0, 0, width, height)

        val glow = RadialGradientPaint(
            Point((w * 0.66).toInt(), (h * 0.34).toInt()),
            (w * 0.52f).coerceAtLeast(120f),
            floatArrayOf(0f, 1f),
            arrayOf(Color(0x28, 0x7A, 0x8E, 110), Color(0x28, 0x7A, 0x8E, 0))
        )
        g2.paint = glow
        g2.fillRect(0, 0, width, height)

        val random = Random(11)
        repeat(90) {
            val x = random.nextInt(width.coerceAtLeast(1))
            val y = random.nextInt(height.coerceAtLeast(1))
            val alpha = 40 + random.nextInt(90)
            val size = if (random.nextBoolean()) 1 else 2
            g2.color = Color(255, 255, 255, alpha)
            g2.fillRect(x, y, size, size)
        }
        g2.clip = null
        g2.color = Palette.border
        g2.drawRoundRect(0, 0, w, h, 20, 20)
        g2.dispose()
        super.paintComponent(g)
    }
}

/** Horizontal glue as a JComponent, so it can go inside [horizontal] and [Card]. */
fun glue(): JComponent = Box.createHorizontalGlue() as JComponent

/** A section label with a thin rule, used above groups of cards. */
fun sectionTitle(text: String): JComponent = JPanel(BorderLayout()).apply {
    isOpaque = false
    alignmentX = Component.LEFT_ALIGNMENT
    val label = JLabel(text).apply {
        font = font(12, Font.BOLD)
        foreground = Palette.muted
    }
    add(label, BorderLayout.WEST)
    add(Box.createHorizontalGlue(), BorderLayout.CENTER)
}

/** Column with a left-aligned stack, used inside cards. */
fun stack(vararg children: JComponent): JPanel = JPanel().apply {
    isOpaque = false
    layout = BoxLayout(this, BoxLayout.Y_AXIS)
    children.forEach {
        it.alignmentX = Component.LEFT_ALIGNMENT
        add(it)
    }
    alignmentX = Component.LEFT_ALIGNMENT
}
