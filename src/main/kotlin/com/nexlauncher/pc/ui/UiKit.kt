package com.nexlauncher.pc.ui

import java.awt.BasicStroke
import java.awt.Color
import java.awt.Component
import java.awt.Cursor
import java.awt.Dimension
import java.awt.Font
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import javax.swing.BorderFactory
import javax.swing.Box
import javax.swing.BoxLayout
import javax.swing.DefaultListCellRenderer
import javax.swing.JButton
import javax.swing.JComboBox
import javax.swing.JComponent
import javax.swing.JLabel
import javax.swing.JList
import javax.swing.JPanel
import javax.swing.JProgressBar
import javax.swing.JScrollPane
import javax.swing.JTextField
import javax.swing.ListCellRenderer
import javax.swing.ScrollPaneConstants
import javax.swing.border.EmptyBorder

/** Colours and type used by every screen. One place, so the app looks like one app. */
object Palette {
    val rail = Color(0x09, 0x0C, 0x11)
    val background = Color(0x0C, 0x10, 0x16)
    val surface = Color(0x13, 0x18, 0x21)
    val surfaceHigh = Color(0x1B, 0x22, 0x2D)
    val border = Color(0x25, 0x2E, 0x3C)
    val text = Color(0xE8, 0xEF, 0xF6)
    val muted = Color(0x8C, 0x9A, 0xAD)
    val accent = Color(0x53, 0xE0, 0x8B)
    val accentInk = Color(0x04, 0x22, 0x10)
    val accentSoft = Color(0x24, 0x40, 0x33)
    val danger = Color(0xFF, 0x6B, 0x6B)
    val warning = Color(0xF2, 0xC5, 0x5B)
    val info = Color(0x5A, 0xB6, 0xFF)
}

private val availableFonts: Set<String> by lazy {
    runCatching {
        java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().availableFontFamilyNames.toSet()
    }.getOrElse { emptySet() }
}

val appFont: String by lazy {
    listOf("Segoe UI Variable Text", "Segoe UI", "Inter", "DejaVu Sans", "Dialog")
        .firstOrNull { it in availableFonts } ?: "Dialog"
}

val monoFont: String by lazy {
    listOf("Cascadia Mono", "Consolas", "JetBrains Mono", "DejaVu Sans Mono", "Monospaced")
        .firstOrNull { it in availableFonts } ?: "Monospaced"
}

fun font(size: Int, style: Int = Font.PLAIN): Font = Font(appFont, style, size)

fun heading(text: String, size: Int = 24): JLabel = JLabel(text).apply {
    font = font(size, Font.BOLD)
    foreground = Palette.text
}

fun subheading(text: String, size: Int = 16): JLabel = JLabel(text).apply {
    font = font(size, Font.BOLD)
    foreground = Palette.text
}

fun caption(text: String, color: Color = Palette.muted, size: Int = 12): JLabel = JLabel(text).apply {
    font = font(size)
    foreground = color
}

/** Rounded surface. Used for every card and section. */
open class Card(
    private val radius: Int = 16,
    private val fill: Color = Palette.surface,
    private val outline: Color? = Palette.border,
    padding: Int = 16
) : JPanel() {
    private val filler = Box.createVerticalGlue()

    init {
        isOpaque = false
        layout = BoxLayout(this, BoxLayout.Y_AXIS)
        border = EmptyBorder(padding, padding, padding, padding)
        super.addImpl(filler, null, -1)
    }

    /** Every child starts at the left edge and fills the card width unless it is a control. */
    override fun addImpl(comp: java.awt.Component?, constraints: Any?, index: Int) {
        if (comp is JComponent && comp !is javax.swing.AbstractButton &&
            comp !is JComboBox<*> && comp !is javax.swing.JSpinner
        ) {
            comp.alignmentX = Component.LEFT_ALIGNMENT
            val height = if (comp is JScrollPane) 220 else comp.preferredSize.height
            comp.maximumSize = Dimension(Int.MAX_VALUE, height)
        }
        if (comp === filler) {
            super.addImpl(comp, constraints, index)
            return
        }
        val position = if (index < 0 || index >= componentCount) componentCount - 1 else index
        super.addImpl(comp, constraints, position)
    }

    override fun paintComponent(g: Graphics) {
        val g2 = g.create() as Graphics2D
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g2.color = fill
        g2.fillRoundRect(0, 0, width - 1, height - 1, radius, radius)
        outline?.let {
            g2.color = it
            g2.stroke = BasicStroke(1f)
            g2.drawRoundRect(0, 0, width - 2, height - 2, radius, radius)
        }
        g2.dispose()
        super.paintComponent(g)
    }
}

/** Flat button with a hover state. No platform look and feel, so it looks the same everywhere. */
class NexButton(
    text: String,
    private val primary: Boolean = false,
    private val danger: Boolean = false,
    private val compact: Boolean = false,
    onClick: () -> Unit
) : JButton(text) {
    private var hover = false
    private val radius = if (compact) 8 else 10

    init {
        isOpaque = false
        isContentAreaFilled = false
        isBorderPainted = false
        isFocusPainted = false
        isRolloverEnabled = true
        cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
        font = font(if (compact) 12 else 13, Font.BOLD)
        foreground = when {
            primary -> Palette.accentInk
            danger -> Palette.danger
            else -> Palette.text
        }
        border = EmptyBorder(
            if (compact) 6 else 10,
            if (compact) 10 else 16,
            if (compact) 6 else 10,
            if (compact) 10 else 16
        )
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
        val fill = when {
            danger -> if (hover) Color(0x3A, 0x1C, 0x1C) else Palette.surfaceHigh
            primary -> if (hover) Palette.accent.brighter() else Palette.accent
            hover -> Palette.surfaceHigh.brighter()
            else -> Palette.surfaceHigh
        }
        g2.color = fill
        g2.fillRoundRect(0, 0, width, height, radius, radius)
        if (!primary && !danger) {
            g2.color = Palette.border
            g2.stroke = BasicStroke(1f)
            g2.drawRoundRect(0, 0, width - 1, height - 1, radius, radius)
        }
        g2.dispose()
        super.paintComponent(g)
    }
}

fun progressBar(): JProgressBar = JProgressBar(0, 100).apply {
    isStringPainted = true
    isBorderPainted = false
    font = font(11)
    foreground = Palette.accent
    background = Palette.surfaceHigh
    preferredSize = Dimension(200, 16)
}

/** Text field that paints its placeholder while empty and unfocused. */
class HintField(private val placeholder: String, columns: Int = 20) : JTextField(columns) {
    override fun paintComponent(g: Graphics) {
        super.paintComponent(g)
        if (text.isEmpty() && !isFocusOwner) {
            val g2 = g.create() as Graphics2D
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
            g2.color = Palette.muted
            g2.font = font(13)
            val metrics = g2.fontMetrics
            g2.drawString(placeholder, insets.left + 2, (height + metrics.ascent - metrics.descent) / 2)
            g2.dispose()
        }
    }
}

fun textField(placeholder: String, columns: Int = 20): JTextField = HintField(placeholder, columns).apply {
    font = font(13)
    foreground = Palette.text
    background = Palette.surfaceHigh
    caretColor = Palette.accent
    border = BorderFactory.createCompoundBorder(
        BorderFactory.createLineBorder(Palette.border),
        EmptyBorder(7, 10, 7, 10)
    )
    toolTipText = placeholder
}

/** Dark renderer shared by every combo box. */
@Suppress("UNCHECKED_CAST")
fun <T> darkRenderer(): ListCellRenderer<T> = object : DefaultListCellRenderer() {
    override fun getListCellRendererComponent(
        list: JList<*>?,
        value: Any?,
        index: Int,
        isSelected: Boolean,
        cellHasFocus: Boolean
    ): Component {
        val component = super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus)
        component.background = if (isSelected) Palette.surfaceHigh.brighter() else Palette.surfaceHigh
        component.foreground = Palette.text
        component.font = font(13)
        return component
    }
} as ListCellRenderer<T>

fun <T> combo(items: List<T>, selected: T? = null): JComboBox<T> {
    val box = JComboBox<T>()
    items.forEach { box.addItem(it) }
    box.apply {
        font = font(13)
        foreground = Palette.text
        background = Palette.surfaceHigh
        isOpaque = true
        border = BorderFactory.createLineBorder(Palette.border)
        if (selected != null) selectedItem = selected
        renderer = darkRenderer()
        // The basic UI honours our colours; Nimbus paints its own light chrome.
        setUI(javax.swing.plaf.basic.BasicComboBoxUI())
    }
    return box
}

fun <T> themedList(model: javax.swing.ListModel<T>): JList<T> = JList(model).apply {
    font = font(13)
    background = Palette.surface
    foreground = Palette.text
    selectionBackground = Palette.surfaceHigh.brighter()
    selectionForeground = Palette.text
    fixedCellHeight = 26
    border = EmptyBorder(4, 6, 4, 6)
}

fun scroll(view: JComponent, verticalAlways: Boolean = false): JScrollPane = JScrollPane(view).apply {
    border = BorderFactory.createEmptyBorder()
    isOpaque = false
    viewport.isOpaque = false
    horizontalScrollBarPolicy = ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER
    verticalScrollBarPolicy = if (verticalAlways) {
        ScrollPaneConstants.VERTICAL_SCROLLBAR_ALWAYS
    } else {
        ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED
    }
    verticalScrollBar.unitIncrement = 18
    verticalScrollBar.preferredSize = Dimension(12, 0)
    verticalScrollBar.background = Palette.surface
}

/** Small rounded tag for status words such as "Ready". */
class Pill(text: String, private val tone: Color = Palette.accent) : JLabel(text) {
    init {
        font = font(11, Font.BOLD)
        foreground = tone
        isOpaque = false
        border = EmptyBorder(3, 9, 3, 9)
    }

    override fun paintComponent(g: Graphics) {
        val g2 = g.create() as Graphics2D
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g2.color = Color(tone.red, tone.green, tone.blue, 28)
        g2.fillRoundRect(0, 0, width, height, height, height)
        g2.dispose()
        super.paintComponent(g)
    }
}

fun spacer(height: Int = 10): JComponent = Box.createVerticalStrut(height) as JComponent

fun horizontal(vararg components: JComponent): JPanel = JPanel().apply {
    isOpaque = false
    layout = BoxLayout(this, BoxLayout.X_AXIS)
    components.forEachIndexed { index, component ->
        if (index > 0) add(Box.createHorizontalStrut(8))
        component.alignmentX = Component.LEFT_ALIGNMENT
        add(component)
    }
    alignmentX = Component.LEFT_ALIGNMENT
}

fun vertical(vararg components: JComponent): JPanel = JPanel().apply {
    isOpaque = false
    layout = BoxLayout(this, BoxLayout.Y_AXIS)
    components.forEach {
        it.alignmentX = Component.LEFT_ALIGNMENT
        add(it)
    }
    alignmentX = Component.LEFT_ALIGNMENT
}

/** The N mark, drawn with the same geometry as branding/nexlauncher-logo.svg. */
fun logoMark(size: Int = 36): JComponent = object : JComponent() {
    init {
        preferredSize = Dimension(size, size)
        minimumSize = Dimension(size, size)
        maximumSize = Dimension(size, size)
        alignmentX = Component.LEFT_ALIGNMENT
    }

    override fun paintComponent(g: Graphics) {
        val g2 = g.create() as Graphics2D
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        val s = minOf(width, height).toFloat()
        g2.color = Palette.accent
        g2.fillRoundRect(0, 0, s.toInt(), s.toInt(), (s * 0.25f).toInt(), (s * 0.25f).toInt())
        g2.color = Palette.accentInk
        g2.stroke = BasicStroke(s * 0.094f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
        val path = java.awt.geom.GeneralPath()
        path.moveTo(s * 0.28125, s * 0.72)
        path.lineTo(s * 0.28125, s * 0.28)
        path.lineTo(s * 0.5, s * 0.59)
        path.lineTo(s * 0.71875, s * 0.28)
        path.lineTo(s * 0.71875, s * 0.72)
        g2.draw(path)
        g2.dispose()
    }
}

/**
 * Number field made of two buttons and a value, so it matches the rest of the window
 * instead of dragging platform chrome into it.
 */
class NumberStepper(initial: Int, private val minimum: Int, private val maximum: Int, private val step: Int) : JPanel() {
    private val label = JLabel("", javax.swing.SwingConstants.CENTER).apply {
        font = font(14, Font.BOLD)
        foreground = Palette.text
        preferredSize = Dimension(64, 26)
    }

    private var current = initial.coerceIn(minimum, maximum)

    var amount: Int
        get() = current
        set(newAmount) {
            current = newAmount.coerceIn(minimum, maximum)
            label.text = current.toString()
        }

    init {
        isOpaque = false
        layout = BoxLayout(this, BoxLayout.X_AXIS)
        alignmentX = Component.LEFT_ALIGNMENT
        maximumSize = Dimension(180, 34)
        preferredSize = Dimension(180, 34)
        val down = NexButton("\u2212", compact = true) { amount = current - step }.apply {
            preferredSize = Dimension(38, 30)
            maximumSize = Dimension(38, 30)
        }
        val up = NexButton("+", compact = true) { amount = current + step }.apply {
            preferredSize = Dimension(38, 30)
            maximumSize = Dimension(38, 30)
        }
        add(down)
        add(Box.createHorizontalStrut(6))
        add(label)
        add(Box.createHorizontalStrut(6))
        add(up)
        label.text = current.toString()
    }
}

/** Keeps a control at a readable width inside a vertical box layout. */
fun <T : JComponent> compact(control: T, width: Int = 320, height: Int = 32): T {
    control.maximumSize = Dimension(width, height)
    control.preferredSize = Dimension(width, height)
    control.alignmentX = Component.LEFT_ALIGNMENT
    return control
}
