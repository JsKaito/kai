package com.kai.events.inventory

import com.kai.api.event.KaiEvent
import net.minecraft.world.inventory.Slot
import net.minecraft.world.item.ItemStack

/**
 * Posted for every click in a menu before it is sent to the server, like SkyHanni's SlotClickEvent. [cancel] drops the
 * click and [makePickblock] sends it as a middle click (pickblock) instead.
 * [input] is the kind of click (THROW for the drop key over a slot) and [carried] the item on the cursor; [slotId] is
 * -999 for a click outside the window, which drops the carried item.
 */
class SlotClickEvent(
    val containerId: Int,
    val slotId: Int,
    val slot: Slot?,
    val item: ItemStack?,
    val input: net.minecraft.world.inventory.ContainerInput,
    val carried: ItemStack,
    /** For a SWAP (number key) the hotbar slot, 40 for the off hand. */
    val button: Int,
) : KaiEvent(), KaiEvent.Cancellable {
    var pickblock: Boolean = false
        private set

    fun makePickblock() {
        pickblock = true
    }
}
