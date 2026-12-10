package com.nexlauncher.pc.ui

import java.awt.BasicStroke
import java.awt.Color
import java.awt.Component
import java.awt.Cursor
import java.awt.Dimension
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.Point
import java.awt.Rectangle
import java.awt.RenderingHints
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.event.MouseMotionAdapter
import javax.swing.Box
import javax.swing.BoxLayout
import javax.swing.JComponent
import javax.swing.JFrame
import javax.swing.JPanel
import javax.swing.border.EmptyBorder

/**
 * Custom window chrome for the Windows build: undecorated frame, an app-drawn title bar,
 * window buttons, drag-to-move and edge resizing. Swing's own decoration cannot be themed,
 * and the platform title bar would break the dark look.
 */
class TitleBar(
    private val frame: JFrame,
    title: String = "NexLauncher",
    subtitle: String = "Minecraft: Java Edition"
) : JPanel() {

    private var dragFrom: Point? = null
    private var frameFrom: Point? = null

    init {
        isOpaque = true
        background = Palette.surface
        layout = BoxLayout(this, BoxLayout.X_AXIS)
        border = EmptyBorder(0, 18, 0, 8)
        preferredSize = Dimension(0, 46)
        maximumSize = Dimension(Int.MAX_VALUE, 46)

        add(logoMark(24))
        add(Box.createHorizontalStrut(10))
        add(subheading(title, 13))
        add(Box.createHorizontalStrut(10))
        add(caption(subtitle, Palette.muted, 11))
        add(Box.createHorizontalGlue())
        add(WindowButton(WindowButton.Kind.MINIMIZE, frame))
        add(WindowButton(WindowButton.Kind.MAXIMIZE, frame))
        add(WindowButton(WindowButton.Kind.CLOSE, frame))

        addMouseListener(object : MouseAdapter() {
            override fun mousePressed(e: MouseEvent) {
                if (e.clickCount == 2 && e.button == MouseEvent.BUTTON1) {
                    toggleMaximize(frame)
                    return
                }
                dragFrom = e.locationOnScreen
                frameFrom = frame.location
            }

            override fun mouseReleased(e: MouseEvent) {
                dragFrom = null
                frameFrom = null
            }
        })
        addMouseMotionListener(object : MouseMotionAdapter() {
            override fun mouseDragged(e: MouseEvent) {
                val from = dragFrom ?: return
                val origin = frameFrom ?: return
                if (frame.extendedState and JFrame.MAXIMIZED_BOTH == JFrame.MAXIMIZED_BOTH) return
                val now = e.locationOnScreen
                frame.setLocation(origin.x + (now.x - from.x), origin.y + (now.y - from.y))
            }
        })
    }

    private class WindowButton(private val kind: Kind, private val frame: JFrame) : JComponent() {
        enum class Kind { MINIMIZE, MAXIMIZE, CLOSE }

        private var hover = false

        init {
            preferredSize = Dimension(44, 34)
            maximumSize = Dimension(44, 34)
            minimumSize = Dimension(44, 34)
            cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
            toolTipText = when (kind) {
                Kind.MINIMIZE -> "Minimize"
                Kind.MAXIMIZE -> "Maximize"
                Kind.CLOSE -> "Close"
            }
            addMouseListener(object : MouseAdapter() {
                override fun mouseClicked(e: MouseEvent) {
                    when (kind) {
                        Kind.MINIMIZE -> frame.extendedState = JFrame.ICONIFIED
                        Kind.MAXIMIZE -> toggleMaximize(frame)
                        Kind.CLOSE -> frame.dispose()
                    }
                }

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
            if (hover) {
                g2.color = if (kind == Kind.CLOSE) Palette.danger else Palette.surfaceHigh
                g2.fillRoundRect(2, 2, width - 4, height - 4, 8, 8)
            }
            g2.color = if (kind == Kind.CLOSE && hover) Color.WHITE else Palette.muted
            g2.stroke = BasicStroke(1.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
            val cx = width / 2
            val cy = height / 2
            when (kind) {
                Kind.MINIMIZE -> g2.drawLine(cx - 5, cy + 3, cx + 5, cy + 3)
                Kind.MAXIMIZE -> g2.drawRect(cx - 5, cy - 5, 10, 10)
                Kind.CLOSE -> {
                    g2.drawLine(cx - 4, cy - 4, cx + 4, cy + 4)
                    g2.drawLine(cx + 4, cy - 4, cx - 4, cy + 4)
                }
            }
            g2.dispose()
        }
    }

    companion object {
        fun toggleMaximize(frame: JFrame) {
            if (frame.extendedState and JFrame.MAXIMIZED_BOTH == JFrame.MAXIMIZED_BOTH) {
                frame.extendedState = JFrame.NORMAL
            } else {
                frame.extendedState = JFrame.MAXIMIZED_BOTH
            }
        }
    }
}

/**
 * Adds edge and corner resizing to an undecorated frame. The listener lives on the root
 * panel and checks a 6-pixel border, so the whole window behaves like a normal Windows app.
 */
fun installResize(frame: JFrame) {
    val state = object {
        var edge: Int = 0
        var from: Point? = null
        var bounds: Rectangle? = null
    }
    val root = frame.contentPane
    root.addMouseListener(object : MouseAdapter() {
        override fun mousePressed(e: MouseEvent) {
            val hit = edgeAt(e.x, e.y, root.width, root.height)
            if (hit == 0) return
            state.edge = hit
            state.from = e.locationOnScreen
            state.bounds = frame.bounds
        }

        override fun mouseReleased(e: MouseEvent) {
            state.edge = 0
            state.from = null
            state.bounds = null
        }
    })
    root.addMouseMotionListener(object : MouseMotionAdapter() {
        override fun mouseMoved(e: MouseEvent) {
            root.cursor = Cursor.getPredefinedCursor(cursorFor(edgeAt(e.x, e.y, root.width, root.height)))
        }

        override fun mouseDragged(e: MouseEvent) {
            if (state.edge == 0) return
            val from = state.from ?: return
            val original = state.bounds ?: return
            if (frame.extendedState and JFrame.MAXIMIZED_BOTH == JFrame.MAXIMIZED_BOTH) return
            val now = e.locationOnScreen
            val dx = now.x - from.x
            val dy = now.y - from.y
            var x = original.x
            var y = original.y
            var w = original.width
            var h = original.height
            val minimum = frame.minimumSize
            if (state.edge and LEFT != 0) {
                val newW = (w - dx).coerceAtLeast(minimum.width)
                x = original.x + (w - newW)
                w = newW
            }
            if (state.edge and RIGHT != 0) w = (w + dx).coerceAtLeast(minimum.width)
            if (state.edge and TOP != 0) {
                val newH = (h - dy).coerceAtLeast(minimum.height)
                y = original.y + (h - newH)
                h = newH
            }
            if (state.edge and BOTTOM != 0) h = (h + dy).coerceAtLeast(minimum.height)
            frame.setBounds(x, y, w, h)
        }
    })
}

private const val LEFT = 1
private const val RIGHT = 2
private const val TOP = 4
private const val BOTTOM = 8

private fun edgeAt(x: Int, y: Int, width: Int, height: Int, margin: Int = 6): Int {
    var edge = 0
    if (x <= margin) edge = edge or LEFT
    if (x >= width - margin) edge = edge or RIGHT
    if (y <= margin) edge = edge or TOP
    if (y >= height - margin) edge = edge or BOTTOM
    return edge
}

private fun cursorFor(edge: Int): Int = when (edge) {
    LEFT, RIGHT -> Cursor.W_RESIZE_CURSOR
    TOP, BOTTOM -> Cursor.N_RESIZE_CURSOR
    LEFT or TOP, RIGHT or BOTTOM -> Cursor.NW_RESIZE_CURSOR
    RIGHT or TOP, LEFT or BOTTOM -> Cursor.NE_RESIZE_CURSOR
    else -> Cursor.DEFAULT_CURSOR
}

/** Small status dot used by the sidebar footer. */
fun statusDot(color: Color, size: Int = 8): JComponent = object : JComponent() {
    init {
        preferredSize = Dimension(size, size)
        minimumSize = Dimension(size, size)
        maximumSize = Dimension(size, size)
        alignmentX = Component.LEFT_ALIGNMENT
    }

    override fun paintComponent(g: Graphics) {
        val g2 = g.create() as Graphics2D
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g2.color = color
        g2.fillOval(0, 0, size, size)
        g2.dispose()
    }
}
