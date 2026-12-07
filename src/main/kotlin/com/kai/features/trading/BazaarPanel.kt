package com.kai.features.trading

import com.kai.Kai
import com.kai.config.ConfigManager
import com.kai.config.features.gui.GuiConfig
import com.kai.ui.Render2D.drawText
import com.kai.ui.Render2D.roundedOutline
import com.kai.ui.Render2D.roundedRect
import com.kai.ui.Render2D.textWidth
import com.kai.ui.ScreenMouse
import com.kai.ui.Theme
import com.kai.utils.compat.McCompat
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import kotlin.math.roundToInt

/**
 * A small clickable list drawn next to a menu (order book and amounts by the bazaar signs, search history, bookmarks):
 * a title, then rows with text on the left and on the right. Rows with an action light up under the mouse and run it
 * when clicked (with whether Shift was held).
 *
 * Rows with an [Row.order] can be dragged with left-click to change their order ([onReorder]); a click without moving
 * still runs their action, when the button is let go.
 *
 * Every panel can be moved by holding right-click on its title and dragging, and made bigger or smaller with the mouse
 * wheel over it; that is kept per [id]. Hovering the title says so.
 */
class BazaarPanel(private val id: String) {
    class Row(
        val left: String,
        val right: String = "",
        val tooltip: String? = null,
        /** Its place among the rows that can be dragged, or -1. */
        val order: Int = -1,
        val action: ((shift: Boolean) -> Unit)? = null,
    ) {
        companion object {
            /** A thin line between two groups of rows. */
            val SEPARATOR = Row("")
        }
    }

    private class Hit(val x: Int, val y: Int, val width: Int, val height: Int, val row: Row)

    private val hits = mutableListOf<Hit>()

    /** The screen the panel was last drawn on, and where (top left corner on screen, unscaled size). */
    private var shownOn: Screen? = null
    private var drawnX = 0f
    private var drawnY = 0f
    private var drawnW = 0
    private var drawnH = 0
    private var drawnScale = 1f
    private var drawnAt = 0L

    /** While dragging with right-click: the mouse and the offset when it started. */
    private var drag: FloatArray? = null

    /** Called when a row is dragged from place [from] to place [to] (see [Row.order]). */
    var onReorder: ((from: Int, to: Int) -> Unit)? = null

    /** A row held with left-click: where the mouse was pressed and whether Shift was held. */
    private class Held(val order: Int, val x: Double, val y: Double, val shift: Boolean)
    private var held: Held? = null

    /** The held row was moved far enough to be dragged, not clicked. */
    private val moving: Boolean
        get() {
            val h = held ?: return false
            val (mx, my) = ScreenMouse.position()
            return kotlin.math.abs(my - h.y) > 3 || kotlin.math.abs(mx - h.x) > 3
        }

    private val layout: GuiConfig.PanelLayout
        get() = Kai.config.gui.panels.getOrPut(id) { GuiConfig.PanelLayout() }

    init {
        panels += this
    }

    /** The width the panel needs for [title] and [rows]. */
    fun width(title: String, rows: List<Row>): Int =
        maxOf(textWidth(title) + 14, rows.maxOfOrNull { textWidth(it.left) + if (it.right.isEmpty()) 0 else textWidth(it.right) + 10 } ?: 0) + PAD * 2

    fun height(rows: List<Row>): Int = PAD * 2 + TITLE_HEIGHT + rows.sumOf { if (it === Row.SEPARATOR) 5 else ROW_HEIGHT }

    /** Draws the panel where it was moved to, or with its top left corner at [x], [y]; [width] 0 = as wide as needed. */
    fun draw(context: GuiGraphicsExtractor, x: Int, y: Int, title: String, rows: List<Row>, mouseX: Int, mouseY: Int, width: Int = 0) {
        hits.clear()
        lastRows = rows
        val w = if (width > 0) width else width(title, rows)
        val h = height(rows)
        val scale = layout.scale.coerceIn(MIN_SCALE, MAX_SCALE)
        drag?.let { start ->
            val (mx, my) = ScreenMouse.position()
            layout.dx = (start[2] + mx - start[0]).roundToInt()
            layout.dy = (start[3] + my - start[1]).roundToInt()
        }
        // Kept on the screen
        val left = (x + layout.dx).toFloat().coerceIn(0f, (context.guiWidth() - w * scale).coerceAtLeast(0f))
        val top = (y + layout.dy).toFloat().coerceIn(0f, (context.guiHeight() - h * scale).coerceAtLeast(0f))
        shownOn = McCompat.currentScreen()
        drawnX = left
        drawnY = top
        drawnW = w
        drawnH = h
        drawnScale = scale
        drawnAt = System.currentTimeMillis()

        // Everything inside is drawn from 0, 0 and scaled; the mouse is turned into the same space
        val localX = ((mouseX - left) / scale).toInt()
        val localY = ((mouseY - top) / scale).toInt()
        val pose = context.pose()
        pose.pushMatrix()
        pose.translate(left, top)
        pose.scale(scale, scale)
        context.roundedRect(0, 0, w, h, Theme.cornerRadius, Theme.WINDOW)
        context.roundedOutline(0, 0, w, h, Theme.cornerRadius, if (drag != null) Theme.accent else Theme.BORDER_STRONG)
        context.drawText(title, PAD, PAD, Theme.accent)
        val overTitle = localX in 0 until w && localY in 0 until PAD + TITLE_HEIGHT - 2
        context.drawText("✥", w - PAD - textWidth("✥"), PAD, if (overTitle || drag != null) Theme.TEXT else Theme.TEXT_SUBTLE)
        var rowY = PAD + TITLE_HEIGHT
        var hovered: Row? = null
        val dragging = moving
        val target = if (dragging) orderAt(rows, localY) else null
        for (row in rows) {
            if (row === Row.SEPARATOR) {
                context.fill(PAD, rowY + 2, w - PAD, rowY + 3, Theme.BORDER_STRONG)
                rowY += 5
                continue
            }
            val over = drag == null && !dragging && row.action != null && localX in 0 until w && localY >= rowY - 1 && localY < rowY + ROW_HEIGHT - 1
            if (dragging && row.order >= 0) {
                // The held row stays lit, and a line shows where it goes
                if (row.order == held?.order) context.fill(2, rowY - 1, w - 2, rowY + ROW_HEIGHT - 1, Theme.withAlpha(Theme.accent, 50))
                if (target != null && row.order == target && target != held?.order) {
                    val lineY = if (target < held!!.order) rowY - 1 else rowY + ROW_HEIGHT - 2
                    context.fill(PAD, lineY, w - PAD, lineY + 1, Theme.accent)
                }
            }
            if (over) {
                context.fill(2, rowY - 1, w - 2, rowY + ROW_HEIGHT - 1, Theme.SURFACE_HOVER)
                hovered = row
            }
            context.drawText(row.left, PAD, rowY + 1, Theme.TEXT)
            if (row.right.isNotEmpty()) context.drawText(row.right, w - PAD - textWidth(row.right), rowY + 1, Theme.TEXT)
            if (row.action != null) hits += Hit(0, rowY - 1, w, ROW_HEIGHT, row)
            rowY += ROW_HEIGHT
        }
        pose.popMatrix()

        val tip = when {
            drag != null || dragging -> null
            overTitle -> "§7Hold right-click on the title and drag to move\n§7Scroll over it to resize"
            else -> hovered?.tooltip
        }
        tip?.let { drawTooltip(context, it, mouseX, mouseY) }
    }

    private fun drawTooltip(context: GuiGraphicsExtractor, tip: String, mouseX: Int, mouseY: Int) {
        val lines = tip.split('\n')
        val tipWidth = lines.maxOf { textWidth(it) } + 8
        val tipX = (mouseX + 10).coerceAtMost(context.guiWidth() - tipWidth - 2)
        val tipY = mouseY + 10
        context.roundedRect(tipX, tipY, tipWidth, lines.size * 10 + 6, 3, Theme.WINDOW)
        context.roundedOutline(tipX, tipY, tipWidth, lines.size * 10 + 6, 3, Theme.BORDER_STRONG)
        lines.forEachIndexed { i, line -> context.drawText(line, tipX + 4, tipY + 4 + i * 10, Theme.TEXT) }
    }

    private fun local(mouseX: Double, mouseY: Double): Pair<Double, Double> =
        (mouseX - drawnX) / drawnScale to (mouseY - drawnY) / drawnScale

    /** Whether the mouse is over the panel. */
    fun contains(mouseX: Double, mouseY: Double): Boolean {
        if (shownOn == null || shownOn !== McCompat.currentScreen() || System.currentTimeMillis() - drawnAt > 250) return false
        val (lx, ly) = local(mouseX, mouseY)
        return lx >= 0 && ly >= 0 && lx < drawnW && ly < drawnH
    }

    /** The rows drawn last, to find where a dragged row is let go. */
    private fun orderAt(rows: List<Row>, localY: Int): Int? {
        var rowY = PAD + TITLE_HEIGHT
        var first: Int? = null
        var last: Int? = null
        for (row in rows) {
            if (row === Row.SEPARATOR) {
                rowY += 5
                continue
            }
            if (row.order >= 0) {
                if (first == null) first = rowY
                last = rowY
                if (localY < rowY + ROW_HEIGHT - 1 && localY >= rowY - 1) return row.order
            }
            rowY += ROW_HEIGHT
        }
        // Above or under all of them: the first or last place
        val orders = rows.filter { it.order >= 0 }.map { it.order }
        if (orders.isEmpty() || first == null || last == null) return null
        return if (localY < first) orders.min() else if (localY >= last) orders.max() else null
    }

    private var lastRows = listOf<Row>()

    private fun hitAt(mouseX: Double, mouseY: Double): Hit? {
        val (lx, ly) = local(mouseX, mouseY)
        return hits.firstOrNull { lx >= it.x && lx < it.x + it.width && ly >= it.y && ly < it.y + it.height }
    }

    /** Runs the action of the row under the mouse. True when a row was clicked. */
    fun click(mouseX: Double, mouseY: Double, shift: Boolean): Boolean {
        if (!contains(mouseX, mouseY)) return false
        val hit = hitAt(mouseX, mouseY) ?: return true
        if (hit.row.order >= 0 && onReorder != null) {
            // Run when let go, unless it was dragged
            held = Held(hit.row.order, mouseX, mouseY, shift)
            return true
        }
        hit.row.action?.invoke(shift)
        return true
    }

    private fun release(mouseX: Double, mouseY: Double) {
        val h = held ?: return
        val wasMoving = moving
        held = null
        if (wasMoving) {
            val (_, ly) = local(mouseX, mouseY)
            val to = orderAt(lastRows, ly.toInt()) ?: return
            if (to != h.order) onReorder?.invoke(h.order, to)
        } else {
            lastRows.firstOrNull { it.order == h.order }?.action?.invoke(h.shift)
        }
    }

    /** Forgets where the panel was drawn, so it gets no clicks until it is drawn again. */
    fun clear() {
        hits.clear()
        shownOn = null
        drag = null
        held = null
    }

    private fun onButton(x: Double, y: Double, button: Int, pressed: Boolean): Boolean {
        if (!pressed) {
            if (button == LEFT && held != null) release(x, y)
            if (button == RIGHT && drag != null) {
                drag = null
                ConfigManager.saveConfig()
            }
            return true
        }
        if (!contains(x, y)) return false
        when (button) {
            LEFT -> click(x, y, Minecraft.getInstance().hasShiftDown())
            RIGHT -> {
                val (_, ly) = local(x, y)
                if (ly < PAD + TITLE_HEIGHT - 2) drag = floatArrayOf(x.toFloat(), y.toFloat(), layout.dx.toFloat(), layout.dy.toFloat())
            }
        }
        return true
    }

    private fun onScroll(x: Double, y: Double, amount: Double): Boolean {
        if (!contains(x, y) || amount == 0.0) return false
        val old = layout.scale
        val new = (old + if (amount > 0) SCALE_STEP else -SCALE_STEP).coerceIn(MIN_SCALE, MAX_SCALE)
        layout.scale = (new * 10).roundToInt() / 10f
        // Grows from the mouse, so what is under it stays there
        val (lx, ly) = local(x, y)
        layout.dx -= (lx * (layout.scale - old)).roundToInt()
        layout.dy -= (ly * (layout.scale - old)).roundToInt()
        ConfigManager.saveConfig()
        return true
    }

    companion object {
        const val PAD = 5
        const val ROW_HEIGHT = 11
        const val TITLE_HEIGHT = 13
        // The game's numbers: 0 and 1 until 26.2, 1 and 3 from 26.3 (SDL)
        private const val LEFT = com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT
        private const val RIGHT = com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT
        private const val MIN_SCALE = 0.5f
        private const val MAX_SCALE = 2.5f
        private const val SCALE_STEP = 0.1f

        private val panels = mutableListOf<BazaarPanel>()

        init {
            ScreenMouse.register(object : ScreenMouse.Handler {
                override fun onButton(screen: Screen, x: Double, y: Double, button: Int, pressed: Boolean): Boolean {
                    // A release goes to the panel being moved (or all of them), never just to the first one
                    if (!pressed) {
                        panels.forEach { if (it.drag != null || it.held != null || it.shownOn === screen) it.onButton(x, y, button, false) }
                        return true
                    }
                    return panels.asReversed().any { it.shownOn === screen && it.onButton(x, y, button, true) }
                }

                override fun onScroll(screen: Screen, x: Double, y: Double, amount: Double): Boolean =
                    panels.asReversed().any { it.shownOn === screen && it.onScroll(x, y, amount) }
            })
        }
    }
}
