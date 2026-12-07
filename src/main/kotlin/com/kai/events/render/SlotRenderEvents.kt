package com.kai.events.render

import com.kai.api.event.KaiEvent
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.world.inventory.Slot
import net.minecraft.world.item.ItemStack

/**
 * Posted for every slot of a menu just before its item is drawn, so a color put here is behind the item and its count
 * (SkyHanni's slot highlights work the same way).
 */
class SlotBackgroundEvent(val screen: AbstractContainerScreen<*>, val context: GuiGraphicsExtractor, val slot: Slot) : KaiEvent() {
    val index: Int get() = slot.index

    /** Fills the slot with [color] (ARGB, use some transparency). */
    fun highlight(color: Int) {
        context.fill(slot.x, slot.y, slot.x + 16, slot.y + 16, color)
    }
}

/** Posted for every slot of a menu when its item is about to be drawn: [replace] shows another item there instead. */
class ReplaceItemEvent(val screen: AbstractContainerScreen<*>, val slot: Slot, val originalItem: ItemStack) : KaiEvent() {
    var replacement: ItemStack? = null
        private set

    fun replace(stack: ItemStack) {
        replacement = stack
    }
}

/**
 * Posted for every slot of a menu after its item is drawn, where the amount text goes: text drawn here is on top of
 * the item, like Skyblocker's slot texts.
 */
class SlotForegroundEvent(val screen: AbstractContainerScreen<*>, val context: GuiGraphicsExtractor, val slot: Slot) : KaiEvent() {
    val stack: ItemStack get() = slot.item

    /** Whether the slot is part of the menu, not of the player inventory below it. */
    val inMenu: Boolean get() = slot.container !is net.minecraft.world.entity.player.Inventory
}

/** Called by the container screen mixin. */
object SlotRenderHooks {
    @JvmStatic
    fun foreground(screen: AbstractContainerScreen<*>, context: GuiGraphicsExtractor, slot: Slot) {
        SlotForegroundEvent(screen, context, slot).post()
    }

    @JvmStatic
    fun background(screen: AbstractContainerScreen<*>, context: GuiGraphicsExtractor, slot: Slot) {
        SlotBackgroundEvent(screen, context, slot).post()
    }

    @JvmStatic
    fun replace(screen: AbstractContainerScreen<*>, slot: Slot, original: ItemStack): ItemStack {
        val event = ReplaceItemEvent(screen, slot, original)
        event.post()
        return event.replacement ?: original
    }
}
