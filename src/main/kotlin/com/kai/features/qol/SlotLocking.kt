package com.kai.features.qol

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.config.ConfigManager
import com.kai.events.inventory.SlotClickEvent
import com.kai.events.render.SlotForegroundEvent
import com.kai.events.minecraft.TickEvent
import com.kai.mixin.AbstractContainerScreenAccessor
import com.kai.module.KaiModule
import com.kai.utils.ChatUtils
import com.kai.utils.SkyBlockUtils
import com.kai.utils.compat.McCompat
import com.mojang.blaze3d.platform.InputConstants
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.screens.ChatScreen
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.world.inventory.ContainerInput
import net.minecraft.world.inventory.Slot
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.atan2
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Like NotEnoughUpdates' slot locking and binding, on the slots of the player's own inventory:
 * - A locked slot can't be clicked, moved, swapped with a number key or dropped, so its item stays where it is.
 * - A slot of the inventory linked to a hotbar slot swaps with it on shift-click, in any menu.
 * Lock with the key on a slot; link by holding the key on one slot and letting go on the other.
 */
@KaiModule
object SlotLocking {
    private val config get() = Kai.config.inventory.slotLocking

    private const val LOCK_TINT = 0x40FF0000
    private const val LINK_COLOR = 0xFF55FFFF.toInt()
    private const val OFF_HAND = 40

    private val active get() = config.enabled && SkyBlockUtils.inSkyBlock

    fun isLocked(index: Int) = active && index in config.lockedSlots

    /** The hotbar slot an inventory slot is linked to, or the inventory slot a hotbar slot is linked to. */
    private fun linkedTo(index: Int): Int? =
        config.links[index] ?: config.links.entries.firstOrNull { it.value == index }?.key

    /** The inventory index of a slot of a menu, or null when the slot is not the player's. */
    private fun indexOf(slot: Slot?): Int? {
        val player = Minecraft.getInstance().player ?: return null
        if (slot == null || slot.container != player.inventory) return null
        return slot.containerSlot
    }


    // ---------------------------------------------------------------- clicks

    /** While the mod sends the swap of a link itself, so its own click is not blocked. */
    private var swapping = false

    @HandleEvent
    fun onSlotClick(event: SlotClickEvent) {
        if (!active || swapping) return
        val index = indexOf(event.slot)

        // Shift-click on a linked slot: swap it with its hotbar slot
        if (index != null && event.input == ContainerInput.QUICK_MOVE) {
            val other = linkedTo(index)
            if (other != null) {
                event.cancel()
                swapLinked(event.containerId, index, other)
                return
            }
        }
        if (index != null && index in config.lockedSlots) return event.cancel()
        // A number key (or the off hand key) that would move a locked hotbar slot
        if (event.input == ContainerInput.SWAP && event.button in config.lockedSlots &&
            (event.button in 0..8 || event.button == OFF_HAND)
        ) {
            event.cancel()
        }
    }

    private fun swapLinked(containerId: Int, a: Int, b: Int) {
        val player = Minecraft.getInstance().player ?: return
        val main = if (a in 0..8) b else a
        val hotbar = if (a in 0..8) a else b
        val menu = player.containerMenu
        val slotId = menu.slots.indexOfFirst { it.container == player.inventory && it.containerSlot == main }
        if (slotId < 0) return
        swapping = true
        try {
            Minecraft.getInstance().gameMode?.handleContainerInput(containerId, slotId, hotbar, ContainerInput.SWAP, player)
        } finally {
            swapping = false
        }
    }

    /** Called by the drop mixin: true cancels dropping from a locked hotbar slot. */
    @JvmStatic
    fun blocksDrop(): Boolean {
        val player = Minecraft.getInstance().player ?: return false
        return isLocked(player.inventory.selectedSlot)
    }

    // ---------------------------------------------------------------- key

    private var wasDown = false
    private var dragStart: Int? = null

    @HandleEvent
    fun onTick(event: TickEvent) {
        val player = Minecraft.getInstance().player ?: return
        val key = config.key
        val down = key > 0 && active && isDown(key)
        val pressed = down && !wasDown
        val released = !down && wasDown
        wasDown = down

        val screen = McCompat.currentScreen()
        if (screen == null) {
            dragStart = null
            if (pressed) toggleLock(player.inventory.selectedSlot)
            return
        }
        if (screen is ChatScreen || screen.focused is EditBox || screen !is AbstractContainerScreen<*>) {
            dragStart = null
            return
        }
        val hovered = indexOf((screen as AbstractContainerScreenAccessor).`kai$getHoveredSlot`())
        if (pressed) dragStart = hovered
        if (released) {
            val start = dragStart ?: return
            dragStart = null
            when {
                hovered == null -> {}
                hovered == start -> toggleLock(start)
                else -> toggleLink(start, hovered)
            }
        }
    }

    private fun toggleLock(index: Int) {
        val locked = config.lockedSlots.add(index)
        if (!locked) config.lockedSlots.remove(index)
        // Locking or unlocking a slot drops its links
        config.links.remove(index)
        config.links.entries.removeIf { it.value == index }
        ConfigManager.saveConfig()
        ChatUtils.chat(if (locked) "§aLocked slot ${slotName(index)}." else "§eUnlocked slot ${slotName(index)}.")
    }

    private fun toggleLink(a: Int, b: Int) {
        val hotbar = listOf(a, b).firstOrNull { it in 0..8 }
        val main = listOf(a, b).firstOrNull { it in 9..35 }
        if (hotbar == null || main == null) {
            ChatUtils.chat("§cA link goes from a slot of your inventory to a slot of your hotbar.")
            return
        }
        if (config.links[main] == hotbar) {
            config.links.remove(main)
            ChatUtils.chat("§eUnlinked ${slotName(main)} from hotbar slot ${hotbar + 1}.")
        } else {
            // One link per slot: drop the old ones of both
            config.links.remove(main)
            config.links.entries.removeIf { it.value == hotbar }
            config.links[main] = hotbar
            ChatUtils.chat("§aLinked ${slotName(main)} to hotbar slot ${hotbar + 1}. Shift-click swaps them.")
        }
        ConfigManager.saveConfig()
    }

    private fun slotName(index: Int) = when (index) {
        in 0..8 -> "hotbar ${index + 1}"
        in 9..35 -> "inventory ${index - 8}"
        in 36..39 -> "armor"
        else -> "off hand"
    }

    private fun isDown(key: Int): Boolean {
        //? if >=26.3 {
        return InputConstants.isKeyDown(key)
        //?} else {
        /*return InputConstants.isKeyDown(Minecraft.getInstance().window, key)
        *///?}
    }

    // ---------------------------------------------------------------- drawing

    /** The lock of each locked slot, drawn with its item: menus and tooltips stay on top of it. */
    @HandleEvent
    fun onSlotForeground(event: SlotForegroundEvent) {
        if (!active) return
        val index = indexOf(event.slot) ?: return
        if (index in config.lockedSlots) drawLock(event.context, event.slot.x, event.slot.y)
    }

    /**
     * Called by the menu mixin after the slots (the pose is at the menu's corner): the link of the slot under the mouse,
     * and the one being made.
     */
    @JvmStatic
    fun drawLinks(screen: AbstractContainerScreen<*>, context: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        if (!active) return
        val player = Minecraft.getInstance().player ?: return
        val access = screen as AbstractContainerScreenAccessor
        val left = access.`kai$getLeftPos`()
        val top = access.`kai$getTopPos`()
        val positions = mutableMapOf<Int, Pair<Int, Int>>()
        for (slot in screen.menu.slots) {
            if (slot.container == player.inventory) positions[slot.containerSlot] = slot.x to slot.y
        }
        val hovered = indexOf(access.`kai$getHoveredSlot`())
        for ((main, hotbar) in config.links) {
            if (hovered != main && hovered != hotbar) continue
            val from = positions[main] ?: continue
            val to = positions[hotbar] ?: continue
            line(context, from.first + 8f, from.second + 8f, to.first + 8f, to.second + 8f)
        }
        // While linking: a line from the slot where the key was pressed to the mouse
        dragStart?.let { start ->
            val from = positions[start] ?: return@let
            line(context, from.first + 8f, from.second + 8f, (mouseX - left).toFloat(), (mouseY - top).toFloat())
        }
    }

    /** Called by the hotbar mixin: the lock of a locked hotbar slot on the HUD. */
    @JvmStatic
    fun drawOnHotbar(context: GuiGraphicsExtractor, x: Int, y: Int) {
        if (!active || config.lockedSlots.isEmpty()) return
        val width = Minecraft.getInstance().window.guiScaledWidth
        val offset = x - (width / 2 - 88)
        if (offset < 0 || offset % 20 != 0) return
        val index = offset / 20
        if (index in 0..8 && index in config.lockedSlots) drawLock(context, x, y)
    }

    /** A light red tint and a small padlock with an outline in the top right corner. */
    private fun drawLock(context: GuiGraphicsExtractor, x: Int, y: Int) {
        context.fill(x, y, x + 16, y + 16, LOCK_TINT)
        val left = x + 9
        val top = y
        for ((row, pixels) in LOCK_ICON.withIndex()) {
            for ((column, pixel) in pixels.withIndex()) {
                val color = LOCK_COLORS[pixel] ?: continue
                context.fill(left + column, top + row, left + column + 1, top + row + 1, color)
            }
        }
    }

    private val LOCK_ICON = listOf(
        ".ooooo.",
        "oo...oo",
        "os...so",
        "ooooooo",
        "ohhhhho",
        "obbkbbo",
        "obbkbbo",
        "odddddo",
        "ooooooo",
    )

    private val LOCK_COLORS = mapOf(
        'o' to 0xFF2A1E05.toInt(),
        's' to 0xFFBFC4CC.toInt(),
        'h' to 0xFFFFE27A.toInt(),
        'b' to 0xFFF5C02A.toInt(),
        'd' to 0xFFD49A12.toInt(),
        'k' to 0xFF3A2A00.toInt(),
    )

    /** A clean 1 pixel straight line from one point to another. */
    private fun line(context: GuiGraphicsExtractor, x1: Float, y1: Float, x2: Float, y2: Float) {
        val dx = x2 - x1
        val dy = y2 - y1
        val length = sqrt(dx * dx + dy * dy)
        if (length < 1f) return
        val pose = context.pose()
        pose.pushMatrix()
        pose.translate(x1, y1)
        pose.rotate(atan2(dy, dx))
        pose.translate(0f, -0.5f)
        context.fill(0, 0, length.roundToInt(), 1, LINK_COLOR)
        pose.popMatrix()
    }
}
