package com.kai.features.qol

import com.kai.api.event.HandleEvent
import com.kai.data.CraftRecipes
import com.kai.events.inventory.InventoryEvent
import com.kai.events.inventory.InventoryOpenEvent
import com.kai.events.inventory.InventoryUpdatedEvent
import com.kai.module.KaiModule
import com.kai.utils.ItemUtils.getInternalName
import com.kai.utils.StringUtils.removeColor
import com.kai.utils.StringUtils.removeItemSymbol
import net.minecraft.world.item.ItemStack

/**
 * Reads Hypixel's recipe menu ("Sulphuric Coal Recipe", from /viewrecipe or a right-click on an item): its 3x3 grid and
 * the item it makes. Every page seen is a recipe for [CraftRecipes.learn], so the Craft Helper also knows the recipes
 * the NEU repository lacks and lets you pick between them.
 */
@KaiModule
object RecipeLearner {
    /** The crafting grid of the menu, row by row, and the slot of what it makes. */
    private val GRID = listOf(10, 11, 12, 19, 20, 21, 28, 29, 30)
    private const val OUTPUT = 25

    @HandleEvent(onlyOnSkyblock = true)
    fun onInventoryOpen(event: InventoryOpenEvent) = read(event)

    @HandleEvent(onlyOnSkyblock = true)
    fun onInventoryUpdated(event: InventoryUpdatedEvent) = read(event)

    private fun read(event: InventoryEvent) {
        val title = event.cleanInventoryName.trim()
        if (!title.endsWith(" Recipe")) return
        CraftRecipes.load()
        val output = event.items[OUTPUT]?.takeIf { !it.isEmpty } ?: return
        val id = output.getInternalName() ?: return
        // The menu is about the item it makes ("<name> Recipe"), so a page of another kind is never read as one
        if (!title.removeSuffix(" Recipe").removeItemSymbol().equals(nameOf(output), ignoreCase = true)) return
        val inputs = LinkedHashMap<String, Double>()
        for (slot in GRID) {
            val stack = event.items[slot]?.takeIf { !it.isEmpty } ?: continue
            val input = stack.getInternalName() ?: return
            inputs[input] = (inputs[input] ?: 0.0) + stack.count
        }
        if (inputs.isEmpty()) return
        CraftRecipes.learn(id, CraftRecipes.Recipe(output.count.coerceAtLeast(1), inputs))
    }

    private fun nameOf(stack: ItemStack) = stack.hoverName.string.removeColor().removeItemSymbol()
}
