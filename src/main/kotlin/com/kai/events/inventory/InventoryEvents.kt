package com.kai.events.inventory

import com.kai.api.event.KaiEvent
import com.kai.utils.StringUtils.removeColor
import net.minecraft.world.item.ItemStack

/**
 * Base of the inventory events. [inventoryName] is the chest title with § color codes, [items] maps the slot
 * number to the item, only for the chest slots (not the player inventory) and only for non-empty slots.
 */
abstract class InventoryEvent(
    val inventoryName: String,
    val inventorySize: Int,
    val items: Map<Int, ItemStack>,
) : KaiEvent() {
    val cleanInventoryName: String = inventoryName.removeColor()
}

/** Posted once after a chest-like inventory opened and its items loaded. */
class InventoryOpenEvent(inventoryName: String, inventorySize: Int, items: Map<Int, ItemStack>) :
    InventoryEvent(inventoryName, inventorySize, items)

/** Posted when the items of the open inventory change, for example while a menu is loading or updating. */
class InventoryUpdatedEvent(inventoryName: String, inventorySize: Int, items: Map<Int, ItemStack>) :
    InventoryEvent(inventoryName, inventorySize, items)

/** Posted when the open inventory is closed. */
class InventoryCloseEvent(val inventoryName: String) : KaiEvent() {
    val cleanInventoryName: String = inventoryName.removeColor()
}
