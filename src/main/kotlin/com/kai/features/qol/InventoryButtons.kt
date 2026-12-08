package com.kai.features.qol

import com.kai.Kai
import com.kai.config.ConfigManager
import com.kai.config.features.qol.InventoryButtonsConfig.InventoryButton
import com.kai.config.features.qol.InventoryButtonsConfig.Row
import com.kai.mixin.AbstractContainerScreenAccessor
import com.kai.module.KaiModule
import com.kai.ui.IconCatalog
import com.kai.ui.ItemIcons
import com.kai.ui.Render2D.drawText
import com.kai.ui.Render2D.roundedOutline
import com.kai.ui.Render2D.roundedRect
import com.kai.ui.Render2D.textWidth
import com.kai.ui.ScreenMouse
import com.kai.ui.Theme
import com.mojang.blaze3d.platform.InputConstants
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import kotlin.math.abs

/**
 * Small buttons in a row just above and just below the inventory, each running the command the player chose.
 *
 * - a click runs the command right away
 * - right-click and drag moves a button to another place of the two rows (dropped on another button, they swap);
 *   while dragging, the places are shown and the one it would go to is green
 * - each row has "Buttons per Row" places and always spans the whole width of the window
 * - buttons that were never moved go one after another, the row above first, then the one below
 */
@KaiModule
object InventoryButtons {
    private val config get() = Kai.config.inventory.inventoryButtons

    private const val GAP = 2
    private const val DRAG_THRESHOLD = 3

    /** How many buttons a row has. */
    private val perRow: Int get() = config.buttonsPerRow.toInt().coerceIn(6, 12)

    /** The size of the buttons: as big as lets [perRow] of them fill the width of the open window. */
    private var size = 16
    private val cell: Int get() = size + GAP

    private class Placed(val button: InventoryButton, val row: Row, val slot: Int, val x: Int, val y: Int)

    /** The window of the open screen, in screen pixels. */
    private class Window(val left: Int, val top: Int, val width: Int, val height: Int) {
        /** How many buttons fit in a row. */
        val slots: Int get() = perRow

        /** The first button starts where the window starts and the last one ends where it ends. */
        fun x(slot: Int) = left + Math.round(slot * (width - size) / (slots - 1).toFloat())
        fun y(row: Row) = if (row == Row.TOP) top - cell else top + height + GAP
    }

    /** The button being moved with the right button: where the mouse went down, and whether it is a drag yet. */
    private class Press(val button: InventoryButton, val startX: Double, val startY: Double, val offsetX: Int, val offsetY: Int) {
        var dragging = false
    }

    private var press: Press? = null
    private val icons = mutableMapOf<String, ItemStack>()

    init {
        ScreenEvents.AFTER_INIT.register { _, screen, _, _ ->
            if (screen !is AbstractContainerScreen<*>) return@register
            press = null
            // The buttons are drawn behind the menu (drawBehind); only the dragged one and the hint go on top
            ScreenEvents.afterExtract(screen).register { _, context, mouseX, mouseY, _ ->
                if (shown(screen)) drawOnTop(context, mouseX, mouseY)
            }
        }
        ScreenMouse.register(object : ScreenMouse.Handler {
            override fun onButton(screen: Screen, x: Double, y: Double, button: Int, pressed: Boolean): Boolean {
                if (screen !is AbstractContainerScreen<*> || !shown(screen)) return false
                if (!pressed) {
                    // The release of a press used here (a click, or the end of a move)
                    val current = press ?: return true
                    press = null
                    if (current.dragging) drop(window(screen), current, x, y)
                    return true
                }
                val hit = placed(window(screen)).firstOrNull { inside(x, y, it.x, it.y) } ?: return false
                when (button) {
                    InputConstants.MOUSE_BUTTON_LEFT -> run(hit.button)
                    InputConstants.MOUSE_BUTTON_RIGHT -> press = Press(hit.button, x, y, (x - hit.x).toInt(), (y - hit.y).toInt())
                    else -> return false
                }
                return true
            }
        })
    }

    /** Not in the storage menus, where storage mods draw their own layout. */
    private fun shown(screen: AbstractContainerScreen<*>) =
        config.buttons.any { active(it) } && !com.kai.utils.StorageMenus.isStorage(screen)

    private fun window(screen: AbstractContainerScreen<*>): Window {
        val access = screen as AbstractContainerScreenAccessor
        size = ((access.`kai$getImageWidth`() - (perRow - 1) * GAP) / perRow).coerceAtLeast(8)
        return Window(
            access.`kai$getLeftPos`(),
            access.`kai$getTopPos`(),
            access.`kai$getImageWidth`(),
            access.`kai$getImageHeight`(),
        )
    }

    private fun inside(mouseX: Double, mouseY: Double, x: Int, y: Int) =
        mouseX >= x && mouseX < x + size && mouseY >= y && mouseY < y + size

    private fun active(button: InventoryButton) = button.enabled && button.command.isNotBlank()

    /** Where each button goes: the place it was moved to when it fits, otherwise the next free place. */
    private fun placed(window: Window): List<Placed> {
        val slots = window.slots
        val taken = mapOf(Row.TOP to arrayOfNulls<InventoryButton>(slots), Row.BOTTOM to arrayOfNulls<InventoryButton>(slots))
        val buttons = config.buttons.filter { active(it) }
        val left = mutableListOf<InventoryButton>()
        for (button in buttons) {
            val row = button.row
            val slot = button.slot
            val places = row?.let { taken.getValue(it) }
            if (places != null && slot != null && slot in 0 until slots && places[slot] == null) places[slot] = button else left += button
        }
        // The rest one after another: the row above first, then the one below
        for (button in left) {
            for (row in Row.entries) {
                val places = taken.getValue(row)
                val free = places.indexOfFirst { it == null }
                if (free >= 0) {
                    places[free] = button
                    break
                }
            }
        }
        val result = mutableListOf<Placed>()
        for ((row, places) in taken) {
            places.forEachIndexed { slot, button ->
                if (button != null) result += Placed(button, row, slot, window.x(slot), window.y(row))
            }
        }
        return result
    }

    /** The place nearest to the dragged button. */
    private fun target(window: Window, press: Press, mouseX: Double, mouseY: Double): Pair<Row, Int> {
        val centerX = mouseX - press.offsetX + size / 2.0
        val centerY = mouseY - press.offsetY + size / 2.0
        val row = Row.entries.minBy { abs(window.y(it) + size / 2.0 - centerY) }
        val slot = (0 until window.slots).minBy { abs(window.x(it) + size / 2.0 - centerX) }
        return row to slot
    }

    /** Puts the dragged button in its new place; a button already there takes the old place of the dragged one. */
    private fun drop(window: Window, press: Press, mouseX: Double, mouseY: Double) {
        val (row, slot) = target(window, press, mouseX, mouseY)
        val all = placed(window)
        val from = all.firstOrNull { it.button === press.button } ?: return
        if (from.row == row && from.slot == slot) return
        all.firstOrNull { it.row == row && it.slot == slot }?.let {
            it.button.row = from.row
            it.button.slot = from.slot
        }
        press.button.row = row
        press.button.slot = slot
        ConfigManager.saveConfig()
    }

    /** The button under the mouse in the last frame, for the hint drawn on top. */
    private var hovered: Placed? = null

    /**
     * Called by the menu mixin right after the menu's background and before anything else of it, so the window, its
     * items, tooltips and every other overlay are drawn over the buttons.
     */
    @JvmStatic
    fun drawBehind(screen: AbstractContainerScreen<*>, context: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        hovered = null
        if (!shown(screen)) return
        val window = window(screen)
        val current = press
        if (current != null && !current.dragging &&
            (abs(mouseX - current.startX) > DRAG_THRESHOLD || abs(mouseY - current.startY) > DRAG_THRESHOLD)
        ) {
            current.dragging = true
        }
        val dragging = current?.takeIf { it.dragging }
        if (dragging != null) drawPlaces(context, window, dragging, mouseX, mouseY)

        for (p in placed(window)) {
            if (p.button === dragging?.button) continue
            val over = dragging == null && inside(mouseX.toDouble(), mouseY.toDouble(), p.x, p.y)
            if (over) hovered = p
            drawButton(context, p.button, p.x, p.y, over)
        }
    }

    private fun drawOnTop(context: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        // The dragged button follows the mouse, on top
        press?.takeIf { it.dragging }?.let { dragging ->
            drawButton(context, dragging.button, mouseX - dragging.offsetX, mouseY - dragging.offsetY, true)
            return
        }
        // The command and how to move it, next to the mouse
        hovered?.let {
            val command = "/" + it.button.command.trim().removePrefix("/")
            val hint = "§8Right-click and drag to move"
            val w = maxOf(textWidth(command), textWidth(hint)) + 8
            val x = mouseX + 8
            val y = mouseY - 24
            context.roundedRect(x, y, w, 24, 3, Theme.WINDOW)
            context.roundedOutline(x, y, w, 24, 3, Theme.BORDER_STRONG)
            context.drawText(command, x + 4, y + 3)
            context.drawText(hint, x + 4, y + 13)
        }
    }

    /** Every place of both rows, faint, and the one the button would go to in green. */
    private fun drawPlaces(context: GuiGraphicsExtractor, window: Window, press: Press, mouseX: Int, mouseY: Int) {
        val faint = Theme.withAlpha(0xFFFFFF, 22)
        for (row in Row.entries) {
            for (slot in 0 until window.slots) {
                val x = window.x(slot)
                val y = window.y(row)
                context.fill(x, y, x + size, y + size, faint)
            }
        }
        val (row, slot) = target(window, press, mouseX.toDouble(), mouseY.toDouble())
        val x = window.x(slot)
        val y = window.y(row)
        context.fill(x, y, x + size, y + size, Theme.withAlpha(0x55FF55, 70))
        context.roundedOutline(x, y, size, size, 3, Theme.withAlpha(0x55FF55, 200))
    }

    private fun drawButton(context: GuiGraphicsExtractor, button: InventoryButton, x: Int, y: Int, highlighted: Boolean) {
        context.roundedRect(x, y, size, size, 3, if (highlighted) Theme.SURFACE_HOVER else Theme.WINDOW)
        context.roundedOutline(x, y, size, size, 3, if (highlighted) Theme.accent else Theme.BORDER_STRONG)
        // The icon is 16 px: scaled to fit the button, keeping a 1 px border
        val scale = (size - 2) / 16f
        val pose = context.pose()
        pose.pushMatrix()
        pose.translate(x + 1f, y + 1f)
        pose.scale(scale, scale)
        drawIcon(context, button.icon.trim(), 0, 0)
        pose.popMatrix()
    }

    /** An icon from the icon picker, a SkyBlock item icon of the mod (ENDER_CHEST), or a Minecraft item; paper otherwise. */
    private fun drawIcon(context: GuiGraphicsExtractor, id: String, x: Int, y: Int) {
        if (id.isNotEmpty() && IconCatalog.has(id)) {
            context.fakeItem(IconCatalog.iconStack(id), x, y)
            return
        }
        if (id.isNotEmpty()) {
            ItemIcons.get(id.uppercase())?.let { texture ->
                context.blit(RenderPipelines.GUI_TEXTURED, texture, x, y, 0f, 0f, 16, 16, 16, 16)
                return
            }
        }
        context.fakeItem(icons.getOrPut(id.lowercase()) { stackOf(id.lowercase()) }, x, y)
    }

    private fun stackOf(id: String): ItemStack {
        val identifier = Identifier.tryParse(id.removePrefix("minecraft:").let { if (':' in id) id else "minecraft:$it" })
        val item = identifier?.let { BuiltInRegistries.ITEM.getOptional(it).orElse(null) }
        return ItemStack(item?.takeIf { it != Items.AIR } ?: Items.PAPER)
    }

    private fun run(button: InventoryButton) {
        val command = button.command.trim().removePrefix("/")
        if (command.isEmpty()) return
        // Through the normal path, so aliases and the mod's own commands work too
        Minecraft.getInstance().player?.connection?.sendCommand(command)
    }
}
