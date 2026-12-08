package com.kai.config.core.gui

import com.kai.Kai
import com.kai.config.ConfigManager
import com.kai.config.core.Position
import com.kai.config.gui.ConfigModel
import com.kai.ui.AnimatedFloat
import com.kai.ui.OverlayRenderer
import com.kai.ui.Render2D.drawText
import com.kai.ui.Render2D.roundedRect
import com.kai.ui.Render2D.shadow
import com.kai.ui.Render2D.textWidth
import com.kai.ui.Theme
import com.kai.ui.easeOutCubic
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.input.KeyEvent
import net.minecraft.client.input.MouseButtonEvent
import net.minecraft.network.chat.Component
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Screen to move overlays with the mouse.
 * Drag to move (snaps to the screen and other overlays, hold Shift to disable), scroll to resize,
 * arrow keys to nudge, right click to open the overlay's settings, Escape to save and close.
 */
class GuiPositionEditor : Screen(Component.literal("Kai GUI Editor")) {
    private var grabbed: GuiEditManager.Entry? = null
    private var selected: GuiEditManager.Entry? = null
    private var grabOffsetX = 0.0
    private var grabOffsetY = 0.0

    // Guide lines shown while an overlay is snapped
    private var snapLineX: Int? = null
    private var snapLineY: Int? = null

    private val openAnimation = AnimatedFloat(0f, speed = 10f)
    private val hoverAnimations = mutableMapOf<Position, AnimatedFloat>()

    override fun extractBackground(context: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        val progress = easeOutCubic(openAnimation.update(1f))
        context.fill(0, 0, width, height, Theme.withAlpha(0xFF05060A.toInt(), (150 * progress).roundToInt()))
    }

    override fun extractRenderState(context: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, partialTick: Float) {
        super.extractRenderState(context, mouseX, mouseY, partialTick)
        val entries = GuiEditManager.visibleEntries()
        val hovered = grabbed ?: entries.lastOrNull { it.contains(mouseX.toDouble(), mouseY.toDouble()) }

        for (entry in entries) {
            val pos = entry.position
            val highlight = hoverAnimations.getOrPut(pos) { AnimatedFloat() }
                .update(if (entry === hovered || entry === selected) 1f else 0f)
            val x = pos.x - 3
            val y = pos.y - 3
            val w = entry.scaledWidth + 6
            val h = entry.scaledHeight + 6

            context.roundedRect(x, y, w, h, 5, Theme.withAlpha(Theme.accent, (18 + 30 * highlight).roundToInt()))
            OverlayRenderer.draw(context, pos, entry.title, entry.lines)
        }

        drawSnapLines(context)
        hovered?.let { drawLabelChip(context, it) }
        drawToolbar(context)
        drawShowAll(context, mouseX, mouseY)
    }

    private fun drawLabelChip(context: GuiGraphicsExtractor, entry: GuiEditManager.Entry) {
        val pos = entry.position
        val text = "${entry.label}  §7${pos.x}, ${pos.y}  ·  ${"%.1f".format(pos.scale)}x  ·  §fScroll wheel §7to resize, §fright click §7to open setting"
        val chipWidth = textWidth(text) + 12
        val chipHeight = 14
        val chipX = pos.x.coerceIn(2, (width - chipWidth - 2).coerceAtLeast(2))
        val above = pos.y - chipHeight - 6
        val chipY = if (above >= 2) above else pos.y + entry.scaledHeight + 6

        context.shadow(chipX, chipY, chipWidth, chipHeight, 4, 50)
        context.roundedRect(chipX, chipY, chipWidth, chipHeight, 4, Theme.accent)
        context.drawText(text, chipX + 6, chipY + 3, 0xFFFFFFFF.toInt())
    }

    /** Where the Show All button is, set when it is drawn. */
    private var showAllButton = intArrayOf(0, 0, 0, 0)

    /** At the top, in the middle: shows every overlay of the mod, not only the ones on screen, until the editor closes. */
    private fun drawShowAll(context: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        val on = GuiEditManager.showAll
        val text = if (on) "§a✔ §fShowing all overlays" else "§fShow All"
        val w = textWidth(text) + 16
        val h = 16
        val x = (width - w) / 2
        val y = 6
        showAllButton = intArrayOf(x, y, w, h)
        val over = mouseX in x until x + w && mouseY in y until y + h
        context.shadow(x, y, w, h, 8, 60)
        context.roundedRect(x, y, w, h, 8, if (on) Theme.accent else if (over) Theme.SURFACE_HOVER else Theme.WINDOW)
        context.drawText(text, x + 8, y + 4)
    }

    private fun drawToolbar(context: GuiGraphicsExtractor) {
        val hints = listOf("Drag" to "move", "Scroll" to "scale", "Arrows" to "nudge", "Right click" to "open setting", "Esc" to "save")
        val parts = hints.map { (key, action) -> "§f$key §7$action" }
        val text = parts.joinToString("   ")
        val toolbarWidth = textWidth(text) + 20
        val toolbarHeight = 18
        val x = (width - toolbarWidth) / 2
        val y = height - toolbarHeight - 10

        context.shadow(x, y, toolbarWidth, toolbarHeight, 9, 70)
        context.roundedRect(x, y, toolbarWidth, toolbarHeight, 9, Theme.WINDOW)
        context.drawText(text, x + 10, y + 5)
    }

    override fun mouseClicked(event: MouseButtonEvent, doubleClick: Boolean): Boolean {
        val (bx, by, bw, bh) = showAllButton
        if (event.x() >= bx && event.x() < bx + bw && event.y() >= by && event.y() < by + bh) {
            GuiEditManager.showAll = !GuiEditManager.showAll
            return true
        }
        val entry = GuiEditManager.visibleEntries().lastOrNull { it.contains(event.x(), event.y()) }
        selected = entry
        if (entry == null) return super.mouseClicked(event, doubleClick)
        if (event.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT) {
            ConfigManager.saveConfig()
            ConfigManager.openConfigGui(settingSearch(entry.label))
            return true
        }
        if (event.button() != com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) return true
        grabbed = entry
        grabOffsetX = event.x() - entry.position.x
        grabOffsetY = event.y() - entry.position.y
        return true
    }

    /** What to search in the config for the settings of an overlay: its name, or its longest word that finds something. */
    private fun settingSearch(label: String): String {
        val clean = label.replace(Regex("§."), "").trim()
        val options = ConfigModel.build(Kai.config).flatMap { it.options }
        if (options.any { it.matches(clean) }) return clean
        return clean.split(" ", "/").filter { it.length > 2 }.sortedByDescending { it.length }
            .firstOrNull { word -> options.any { it.matches(word) } } ?: clean
    }

    override fun mouseDragged(event: MouseButtonEvent, dragX: Double, dragY: Double): Boolean {
        val entry = grabbed ?: return super.mouseDragged(event, dragX, dragY)
        val pos = entry.position
        var newX = (event.x() - grabOffsetX).roundToInt()
        var newY = (event.y() - grabOffsetY).roundToInt()

        snapLineX = null
        snapLineY = null
        if (event.modifiers() and SHIFT_MODIFIER == 0) {
            snap(newX, entry.scaledWidth, xTargets(entry))?.let { (snapped, line) ->
                newX = snapped
                snapLineX = line
            }
            snap(newY, entry.scaledHeight, yTargets(entry))?.let { (snapped, line) ->
                newY = snapped
                snapLineY = line
            }
        }

        pos.x = newX.coerceIn(0, (width - entry.scaledWidth).coerceAtLeast(0))
        pos.y = newY.coerceIn(0, (height - entry.scaledHeight).coerceAtLeast(0))
        return true
    }

    /**
     * While an overlay is snapped, a line across the screen where it snapped: brighter for the screen's center
     * (vertical, horizontal, or both).
     */
    private fun drawSnapLines(context: GuiGraphicsExtractor) {
        if (grabbed == null) return
        snapLineX?.let { x ->
            val center = x == width / 2
            val color = if (center) Theme.withAlpha(Theme.accent, 230) else Theme.withAlpha(0xFFFFFFFF.toInt(), 120)
            val lx = x.coerceIn(0, width - 1)
            context.fill(lx, 0, lx + 1, height, color)
        }
        snapLineY?.let { y ->
            val center = y == height / 2
            val color = if (center) Theme.withAlpha(Theme.accent, 230) else Theme.withAlpha(0xFFFFFFFF.toInt(), 120)
            val ly = y.coerceIn(0, height - 1)
            context.fill(0, ly, width, ly + 1, color)
        }
    }

    /** Lines an overlay can snap to horizontally: screen edges, center and other overlays. */
    private fun xTargets(moving: GuiEditManager.Entry): List<Int> = buildList {
        add(0)
        add(width / 2)
        add(width)
        for (other in GuiEditManager.visibleEntries()) {
            if (other === moving) continue
            add(other.position.x)
            add(other.position.x + other.scaledWidth / 2)
            add(other.position.x + other.scaledWidth)
        }
    }

    private fun yTargets(moving: GuiEditManager.Entry): List<Int> = buildList {
        add(0)
        add(height / 2)
        add(height)
        for (other in GuiEditManager.visibleEntries()) {
            if (other === moving) continue
            add(other.position.y)
            add(other.position.y + other.scaledHeight / 2)
            add(other.position.y + other.scaledHeight)
        }
    }

    /**
     * Snaps the start, center or end of an overlay to the closest target line.
     * Returns the new start coordinate and the line to draw, or null if nothing is close enough.
     */
    private fun snap(start: Int, size: Int, targets: List<Int>): Pair<Int, Int>? {
        var best: Pair<Int, Int>? = null
        var bestDistance = SNAP_DISTANCE + 1
        for (target in targets) {
            for (offset in intArrayOf(0, size / 2, size)) {
                val distance = abs(start + offset - target)
                if (distance < bestDistance) {
                    bestDistance = distance
                    best = (target - offset) to target
                }
            }
        }
        return best
    }

    override fun mouseReleased(event: MouseButtonEvent): Boolean {
        grabbed = null
        snapLineX = null
        snapLineY = null
        return super.mouseReleased(event)
    }

    override fun mouseScrolled(mouseX: Double, mouseY: Double, scrollX: Double, scrollY: Double): Boolean {
        val entry = GuiEditManager.visibleEntries().lastOrNull { it.contains(mouseX, mouseY) }
            ?: return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY)
        selected = entry
        val pos = entry.position
        pos.scale = ((pos.scale + scrollY.toFloat() * 0.1f) * 10).roundToInt() / 10f
        pos.scale = pos.scale.coerceIn(Position.MIN_SCALE, Position.MAX_SCALE)
        return true
    }

    override fun keyPressed(event: KeyEvent): Boolean {
        val entry = selected ?: return super.keyPressed(event)
        val pos = entry.position
        val step = if (event.modifiers() and SHIFT_MODIFIER != 0) 10 else 1
        when (event.key()) {
            KEY_LEFT -> pos.x = (pos.x - step).coerceAtLeast(0)
            KEY_RIGHT -> pos.x = (pos.x + step).coerceAtMost((width - entry.scaledWidth).coerceAtLeast(0))
            KEY_UP -> pos.y = (pos.y - step).coerceAtLeast(0)
            KEY_DOWN -> pos.y = (pos.y + step).coerceAtMost((height - entry.scaledHeight).coerceAtLeast(0))
            else -> return super.keyPressed(event)
        }
        return true
    }

    override fun isPauseScreen(): Boolean = false

    override fun removed() {
        super.removed()
        GuiEditManager.onEditorClosed()
    }

    private companion object {
        const val SNAP_DISTANCE = 6
        const val SHIFT_MODIFIER = com.mojang.blaze3d.platform.InputConstants.MOD_SHIFT
        const val KEY_RIGHT = com.mojang.blaze3d.platform.InputConstants.KEY_RIGHT
        const val KEY_LEFT = com.mojang.blaze3d.platform.InputConstants.KEY_LEFT
        const val KEY_DOWN = com.mojang.blaze3d.platform.InputConstants.KEY_DOWN
        const val KEY_UP = com.mojang.blaze3d.platform.InputConstants.KEY_UP
    }
}
