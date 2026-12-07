package com.kai.events.render

import com.kai.api.event.KaiEvent
import com.kai.mixin.AbstractContainerScreenAccessor
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen

/**
 * Posted every frame while a chest-like menu (not the player's own inventory) is open, after it is drawn.
 * [highlightSlot] colors a slot, like SkyHanni's slot highlights.
 */
class ContainerRenderEvent(val screen: AbstractContainerScreen<*>, val context: GuiGraphicsExtractor) : KaiEvent() {
    private fun slotX(slot: net.minecraft.world.inventory.Slot) = (screen as AbstractContainerScreenAccessor).`kai$getLeftPos`() + slot.x
    private fun slotY(slot: net.minecraft.world.inventory.Slot) = (screen as AbstractContainerScreenAccessor).`kai$getTopPos`() + slot.y

    /** Draws the count and bars of [stack] on the slot with [index]: put it after any fill, so the number stays in front. */
    fun drawDecorations(index: Int, stack: net.minecraft.world.item.ItemStack) {
        val slot = screen.menu.slots.getOrNull(index) ?: return
        if (!stack.isEmpty) context.itemDecorations(net.minecraft.client.Minecraft.getInstance().font, stack, slotX(slot), slotY(slot))
    }

    /**
     * Fills the 16x16 area of the slot with [index] in the menu with [color] (ARGB, use some transparency). The count of the
     * item is drawn again over the fill, unless [decorate] is false (the caller draws it).
     */
    fun highlightSlot(index: Int, color: Int, decorate: Boolean = true) {
        val slot = screen.menu.slots.getOrNull(index) ?: return
        val x = slotX(slot)
        val y = slotY(slot)
        context.fill(x, y, x + 16, y + 16, color)
        if (decorate) drawDecorations(index, slot.item)
    }
}
