package com.kai.features.trading

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.data.InventoryData
import com.kai.events.inventory.ToolTipEvent
import com.kai.events.render.SlotBackgroundEvent
import com.kai.module.KaiModule
import com.kai.utils.ItemUtils.getCleanLore
import com.kai.utils.ItemUtils.getCleanName
import com.kai.utils.ItemUtils.getSkyBlockId
import com.kai.utils.StringUtils.addSeparators
import com.kai.utils.StringUtils.removeColor
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.item.ItemStack

/**
 * Auction House browsing (the browser and its searches): a stack of several items shows its price per item under the
 * price, and among the BIN auctions of the same item on the page the cheapest per item is marked in green.
 */
@KaiModule
object AuctionPerItem {
    private val config get() = Kai.config.auctionHouse

    private val pricePattern = Regex("^(Buy it now|Top bid|Starting bid): ([0-9,]+) coins")
    private const val BEST_COLOR = 0x9055FF55.toInt()

    private class Price(val perItem: Double, val bin: Boolean)

    private var lastStacks: List<ItemStack> = emptyList()
    private var bestSlots: Set<Int> = emptySet()

    private fun inBrowser(): Boolean = InventoryData.openInventoryName?.removeColor()?.startsWith("Auctions") == true

    /** The price of an auction: its BIN price, else its top bid, else its starting bid. */
    private fun ItemStack.price(): Price? {
        val found = getCleanLore().mapNotNull { pricePattern.find(it.trim()) }
        val match = found.firstOrNull { it.groupValues[1] == "Buy it now" }
            ?: found.firstOrNull { it.groupValues[1] == "Top bid" }
            ?: found.firstOrNull() ?: return null
        val coins = match.groupValues[2].replace(",", "").toDoubleOrNull() ?: return null
        return Price(coins / count.coerceAtLeast(1), match.groupValues[1] == "Buy it now")
    }

    @HandleEvent(onlyOnSkyblock = true)
    fun onToolTip(event: ToolTipEvent) {
        if (!config.pricePerItem || !inBrowser()) return
        val stack = event.itemStack
        if (stack.count <= 1) return
        val price = stack.price() ?: return
        val at = event.lines.indexOfFirst { pricePattern.containsMatchIn(it.removeColor().trim()) }
        if (at < 0) return
        event.insertLine(at + 1, "§7Per item: §6${formatCoins(price.perItem)} coins")
    }

    private fun formatCoins(coins: Double): String =
        if (coins >= 100) Math.round(coins).addSeparators() else "%.1f".format(coins).removeSuffix(".0")

    @HandleEvent(onlyOnSkyblock = true)
    fun onSlotBackground(event: SlotBackgroundEvent) {
        if (!config.highlightBestValue || !inBrowser()) return
        if (event.slot.container is Inventory) return
        if (event.index in best(event.screen)) event.highlight(BEST_COLOR)
    }

    /** The slots of the cheapest BIN per item of each item with more than one BIN on the page; read again when the page changes. */
    private fun best(screen: AbstractContainerScreen<*>): Set<Int> {
        val slots = screen.menu.slots.filter { it.container !is Inventory }
        val stacks = slots.map { it.item }
        if (stacks.size == lastStacks.size && stacks.indices.all { stacks[it] === lastStacks[it] }) return bestSlots
        lastStacks = stacks

        val bins = slots.mapNotNull { slot ->
            val stack = slot.item
            if (stack.isEmpty) return@mapNotNull null
            val price = stack.price()?.takeIf { it.bin } ?: return@mapNotNull null
            Triple(stack.getSkyBlockId() ?: stack.getCleanName(), slot.index, price.perItem)
        }
        bestSlots = bins.groupBy { it.first }.values
            .filter { it.size > 1 }
            .flatMap { group ->
                val cheapest = group.minOf { it.third }
                group.filter { it.third <= cheapest }.map { it.second }
            }.toSet()
        return bestSlots
    }
}
