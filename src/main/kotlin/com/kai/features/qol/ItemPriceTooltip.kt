package com.kai.features.qol

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.data.ItemPriceApi
import com.kai.data.PriceHistory
import com.kai.events.inventory.ToolTipEvent
import com.kai.features.trading.AuctionUndercut
import com.kai.module.KaiModule
import com.kai.utils.ItemUtils.getCleanLore
import com.kai.utils.ItemUtils.getCleanName
import com.kai.utils.ItemUtils.getInternalName
import com.kai.utils.SkyBlockUtils
import com.kai.utils.StringUtils.addSeparators
import com.kai.utils.StringUtils.parseNumber
import com.kai.utils.StringUtils.shortFormat
import com.kai.utils.compat.McCompat
import net.minecraft.client.Minecraft
import net.minecraft.world.item.ItemStack
import java.util.Locale

/**
 * Prices at the bottom of item tooltips, like Skyblocker's price tooltips:
 * - bazaar items: the highest buy order and the lowest sell offer
 * - other items: the lowest BIN, and the estimated value with what was applied to it ([ItemValueCalculator])
 * Holding Shift multiplies by the amount: the stack, the amount of a bazaar order, or what a sack holds.
 */
@KaiModule
object ItemPriceTooltip {
    private val config get() = Kai.config.inventory.itemPrices

    private val orderAmountPattern = Regex("^(?:Order|Offer) amount: ([\\d,]+)x")
    private val sackStoredPattern = Regex("^Stored: ([\\d,.]+[kKmM]?)/")
    private val orderNamePattern = Regex("^(?:BUY|SELL) ")
    private val experimentPattern = Regex("(?:Superpairs|Chronomatron|Ultrasequencer)")

    @HandleEvent
    fun onToolTip(event: ToolTipEvent) {
        if (!SkyBlockUtils.inSkyBlock || !config.enabled || !ItemPriceApi.loaded) return
        val stack = event.itemStack
        if (stack.isEmpty) return
        val lore = stack.getCleanLore()
        val id = itemId(stack, lore) ?: return

        val amount = amountOf(stack, lore)
        val shift = config.stackOnShift && Minecraft.getInstance().hasShiftDown()
        val multiplier = if (shift) amount else 1
        val suffix = if (shift && amount > 1) " §7(${amount.addSeparators()}x)" else ""
        val lines = mutableListOf<String>()

        if (ItemPriceApi.ironman) {
            ItemPriceApi.npcPrice(id)?.let { lines += "§6NPC Price: §e${coins(it * multiplier)}$suffix" }
        } else if (ItemPriceApi.bazaarId(id) != null) {
            if (config.bazaar) {
                val average = if (config.averagePrice) ItemPriceApi.bazaarId(id)?.let(PriceHistory::bazaar) else null
                lines += "§6Bazaar Buy Order: " + (ItemPriceApi.bazaarBuyOrder(id)?.let { "§e${coins(it * multiplier)}$suffix" } ?: "§cNone") +
                    averageText(average, average?.sell, multiplier)
                lines += "§6Bazaar Sell Offer: " + (ItemPriceApi.bazaarSellOffer(id)?.let { "§e${coins(it * multiplier)}$suffix" } ?: "§cNone") +
                    averageText(average, average?.buy, multiplier)
            }
        } else {
            // Your own auctions in Manage Auctions: the live price of the undercut check, not the smoothed one
            val lowestBin = AuctionUndercut.liveLowestBin(stack)?.toDouble() ?: ItemPriceApi.lowestBin(id)
            if (config.lowestBin && lowestBin != null) {
                // Pets (NEU ids like "ENDER_DRAGON;4") mix every rarity in Coflnet, so they get no average
                val average = if (config.averagePrice && ';' !in id) PriceHistory.auction(id) else null
                lines += "§6Lowest BIN: §e${coins(lowestBin * multiplier)}$suffix" +
                    if (';' in id) "" else averageText(average, average?.sell, multiplier)
            }
            if (config.estimatedValue) addEstimatedValue(stack, lines, multiplier, suffix)
        }
        if (config.npcPrice && !ItemPriceApi.ironman) {
            ItemPriceApi.npcPrice(id)?.let { lines += "§6NPC Price: §e${coins(it * multiplier)}$suffix" }
        }
        if (lines.isEmpty()) return
        if (config.stackOnShift && !shift && amount > 1) lines += "§8Hold Shift for ${amount.addSeparators()}x"
        lines.forEach(event::addLine)
    }

    private fun addEstimatedValue(stack: ItemStack, lines: MutableList<String>, multiplier: Int, suffix: String) {
        val result = ItemValueCalculator.calculate(stack) ?: return
        // Only worth a line when something applied to the item adds to its price
        if (result.extras < 1) return
        lines += "§6Estimated Value: §e${coins(result.total * multiplier)}$suffix"
        if (!config.breakdown || result.parts.isEmpty()) return
        if (config.breakdownOnShift && !Minecraft.getInstance().hasShiftDown()) {
            lines += "§8Hold Shift for the breakdown"
            return
        }
        if (result.base > 0) lines += " §8• §7Item: §e${coins(result.base)}"
        result.parts.sortedByDescending { it.value }.forEach { lines += " §8• §7${it.label}: §e${coins(it.value)}" }
    }

    /**
     * The id to price. Items of bazaar orders and of the bazaar menus have no SkyBlock id, so their name is looked up
     * ("BUY Enchanted Diamond" is ENCHANTED_DIAMOND).
     */
    private fun itemId(stack: ItemStack, lore: List<String>): String? {
        stack.getInternalName()?.let { return it }
        // Experiment rewards (Superpairs cards, rare books…) are menu items with no SkyBlock id: priced by name.
        // Books may be named "Enchanted Book" with the enchantment on the first lore line
        val screenTitle = McCompat.currentScreen()?.title?.string.orEmpty()
        if (experimentPattern.containsMatchIn(screenTitle)) {
            val name = stack.getCleanName()
            val named = if (name == "Enchanted Book") lore.firstOrNull { it.isNotBlank() }?.trim() ?: name else name
            return com.kai.features.trading.BazaarContext.productIdOf(named) ?: ItemPriceApi.idOfName(named)
        }
        val inBazaar = lore.any { orderAmountPattern.containsMatchIn(it) } ||
            McCompat.currentScreen()?.title?.string?.contains("Bazaar") == true
        if (!inBazaar) return null
        return ItemPriceApi.idOfName(stack.getCleanName().replace(orderNamePattern, ""))
    }

    /** How many items the tooltip is about: a bazaar order, a sack, or the stack. */
    fun amountOf(stack: ItemStack, lore: List<String>): Int {
        for (line in lore) {
            orderAmountPattern.find(line)?.let { match -> match.groupValues[1].replace(",", "").toIntOrNull()?.let { return it } }
            sackStoredPattern.find(line)?.let { match -> match.groupValues[1].parseNumber()?.let { return it.toInt().coerceAtLeast(1) } }
        }
        return stack.count
    }

    /**
     * The 5-day average after a price: "…" while it loads, "no data" when Coflnet has none, and the real number of
     * days ("2d avg") when it only has data for less than 5 days (new or rarely sold items).
     */
    private fun averageText(average: PriceHistory.Average?, value: Double?, multiplier: Int): String {
        if (!config.averagePrice) return ""
        if (average == null) return " §8(5d avg: …)"
        if (value == null) return " §8(5d avg: no data)"
        val days = kotlin.math.ceil(average.days).toInt().coerceIn(1, 5)
        return " §8(${days}d avg: ${coins(value * multiplier)})"
    }

    /** "1.25M" or "1,254,321", as set in the config. Values under 1,000 keep one decimal. */
    fun coins(value: Double): String = when {
        value < 1000 -> String.format(Locale.US, "%,.1f", value).removeSuffix(".0")
        config.roundPrices -> value.shortFormat()
        else -> String.format(Locale.US, "%,.0f", value)
    }
}
