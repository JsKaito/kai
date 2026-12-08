package com.kai.features.qol

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.config.features.qol.ChestValueConfig.SortingTypeEntry
import com.kai.data.ItemPriceApi
import com.kai.events.inventory.InventoryCloseEvent
import com.kai.events.inventory.InventoryOpenEvent
import com.kai.events.inventory.InventoryUpdatedEvent
import com.kai.events.render.ContainerRenderEvent
import com.kai.module.KaiModule
import com.kai.ui.OverlayLine
import com.kai.utils.ItemUtils.getCleanLore
import com.kai.utils.ItemUtils.getFormattedName
import com.kai.utils.ItemUtils.getInternalName
import com.kai.utils.SkyBlockUtils
import com.kai.utils.StringUtils.addSeparators
import com.kai.utils.StringUtils.shortFormat
import net.minecraft.world.item.ItemStack

/**
 * Lists the value of the items in the chest you open, with the total, like SkyHanni's Estimated Chest Value. Works in
 * chests, ender chests, backpacks and vaults. The value is the price of the item (see General > Price Source) times
 * its amount: the extras SkyHanni adds (enchantments, reforges, gems...) are not counted.
 */
@KaiModule
object ChestValue {
    private val config get() = Kai.config.inventory.chestValue

    private class Entry(val stack: ItemStack, var amount: Int, var total: Double)

    private var inventoryName = ""
    private var items = emptyMap<Int, ItemStack>()
    private var lines = emptyList<OverlayLine>()
    private var lastUpdate = 0L

    private val chestNames = Regex("""Chest|Large Chest|Personal Vault|Chest Storage|Wood Chest\+|Ender Chest \(\d+/\d+\)|.*Backpack.*Slot #\d+.*""")

    /** The Ender Chest pages and backpacks of /storage, shown only with In Storage. */
    private val storageNames = Regex("""Ender Chest \(\d+/\d+\)|.*Backpack.*Slot #\d+.*""")

    @HandleEvent
    fun onOpen(event: InventoryOpenEvent) = load(event.cleanInventoryName, event.items)

    @HandleEvent
    fun onUpdated(event: InventoryUpdatedEvent) = load(event.cleanInventoryName, event.items)

    @HandleEvent
    fun onClose(event: InventoryCloseEvent) {
        items = emptyMap()
        lines = emptyList()
    }

    private fun load(name: String, newItems: Map<Int, ItemStack>) {
        inventoryName = name
        items = newItems
        update()
    }

    private fun update() {
        lastUpdate = System.currentTimeMillis()
        lines = if (isEnabled() && chestNames.matches(inventoryName) && (config.inStorage || !storageNames.matches(inventoryName))) buildLines() else emptyList()
    }

    private fun isEnabled() = SkyBlockUtils.inSkyBlock && config.enabled

    @HandleEvent
    fun onRender(event: ContainerRenderEvent) {
        if (!isEnabled() || items.isEmpty()) return
        // Prices can arrive after the chest opened
        if (System.currentTimeMillis() - lastUpdate > 2000) update()
        if (lines.isEmpty()) return
        config.position.renderLines(event.context, lines, "Chest Value")
    }

    private fun buildLines(): List<OverlayLine> {
        val entries = mutableMapOf<String, Entry>()
        for (stack in items.values) {
            val id = stack.getInternalName() ?: continue
            if (config.ignoreSoulbound && stack.getCleanLore().any { it.startsWith("* Soulbound *") || it.startsWith("Soulbound") }) continue
            val price = ItemPriceApi.getPrice(id) ?: continue
            val entry = entries.getOrPut("$id+$price") { Entry(stack, 0, 0.0) }
            entry.amount += stack.count
            entry.total += price * stack.count
        }
        if (entries.isEmpty()) return emptyList()

        val sorted = when (config.sortingType) {
            SortingTypeEntry.DESCENDING -> entries.values.sortedByDescending { it.total }
            SortingTypeEntry.ASCENDING -> entries.values.sortedBy { it.total }
        }
        val showing = minOf(config.itemToShow, sorted.size)
        val result = mutableListOf(OverlayLine("§7Estimated Chest Value: §o(Showing $showing of ${sorted.size} items)"))
        var rendered = 0
        for (entry in sorted) {
            if (rendered >= config.itemToShow) break
            val text = "${entry.stack.getFormattedName()} §7x${entry.amount.addSeparators()}: §6${entry.total.formatPrice()}"
            result.add(OverlayLine(text, itemIcon = if (config.showStacks) entry.stack else null))
            rendered++
        }
        result.add(OverlayLine("§aTotal value: §6${sorted.sumOf { it.total }.formatPrice()} coins"))
        return result
    }

    private fun Double.formatPrice() = shortFormat()
}
