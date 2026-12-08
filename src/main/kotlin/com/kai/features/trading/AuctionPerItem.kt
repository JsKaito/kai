package com.kai.features.trading

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.data.InventoryData
import com.kai.events.inventory.ToolTipEvent
import com.kai.events.render.SlotForegroundEvent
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
 * price, and among the BIN auctions of the same item on the page the cheapest per item gets a gold dot.
 */
@KaiModule
object AuctionPerItem {
    private val config get() = Kai.config.auctionHouse

    private val pricePattern = Regex("^(Buy it now|Top bid|Starting bid): ([0-9,]+) coins")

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
    fun onSlotForeground(event: SlotForegroundEvent) {
        if (!config.bestValueDot || !inBrowser() || !event.inMenu) return
        if (event.slot.index in best(event.screen)) goldDot(event.context, event.slot.x + 11, event.slot.y)
    }

    /** A small round gold dot of 5x5 pixels at [x], [y], in the top right corner of the slot. */
    private fun goldDot(context: net.minecraft.client.gui.GuiGraphicsExtractor, x: Int, y: Int) {
        context.fill(x + 1, y, x + 4, y + 5, 0xFF7A5A00.toInt())
        context.fill(x, y + 1, x + 5, y + 4, 0xFF7A5A00.toInt())
        context.fill(x + 1, y + 1, x + 4, y + 4, 0xFFFFC21A.toInt())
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
