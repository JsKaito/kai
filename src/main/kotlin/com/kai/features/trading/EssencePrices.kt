package com.kai.features.trading

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.data.ItemPriceApi
import com.kai.events.inventory.InventoryEvent
import com.kai.events.inventory.InventoryOpenEvent
import com.kai.events.inventory.InventoryUpdatedEvent
import com.kai.events.inventory.ToolTipEvent
import com.kai.module.KaiModule
import com.kai.utils.ItemUtils.getCleanLore
import com.kai.utils.StringUtils.addSeparators
import com.kai.utils.StringUtils.removeColor
import com.kai.utils.StringUtils.shortFormat

/**
 * Essence prices, like BtrBz's: on anything that costs essence (essence shops, star upgrades, perks...), what that
 * essence costs on the bazaar, bought instantly or with a buy order, and what you still need to buy when the menu says
 * how much you own. Your essence balances ("Your Undead Essence: 1,234") also get their coin value.
 */
@KaiModule
object EssencePrices {
    private val config get() = Kai.config.bazaar.essence

    private val types = listOf("Undead", "Wither", "Dragon", "Spider", "Gold", "Diamond", "Ice", "Crimson")
    private val typeGroup = types.joinToString("|")

    /** "Undead Essence x100", "100x Undead Essence", "100 Undead Essence" */
    private val costPatterns = listOf(
        Regex("^($typeGroup) Essence x([\\d,]+)$"),
        Regex("^([\\d,]+)x? ($typeGroup) Essence$"),
    )
    private val ownedPatterns = listOf(
        Regex("You currently own ([\\d,]+) ($typeGroup) Essence"),
        Regex("^Your ($typeGroup) Essence: ([\\d,]+)"),
    )

    /** What the open menu says you own of each essence. */
    private var owned: Map<String, Long> = emptyMap()

    @HandleEvent(onlyOnSkyblock = true)
    fun onOpen(event: InventoryOpenEvent) = read(event)

    @HandleEvent(onlyOnSkyblock = true)
    fun onUpdate(event: InventoryUpdatedEvent) = read(event)

    private fun read(event: InventoryEvent) {
        if (!config.enabled) return
        val found = HashMap<String, Long>()
        for (stack in event.items.values) {
            for (line in stack.getCleanLore()) ownedIn(line.trim())?.let { (type, amount) -> found[type] = amount }
        }
        owned = found
    }

    private fun ownedIn(line: String): Pair<String, Long>? {
        ownedPatterns[0].find(line)?.let { return it.groupValues[2] to it.groupValues[1].count() }
        ownedPatterns[1].find(line)?.let { return it.groupValues[1] to it.groupValues[2].count() }
        return null
    }

    private fun String.count(): Long = replace(",", "").toLongOrNull() ?: 0

    private fun costIn(line: String): Pair<String, Long>? {
        costPatterns[0].find(line)?.let { return it.groupValues[1] to it.groupValues[2].count() }
        costPatterns[1].find(line)?.let { return it.groupValues[2] to it.groupValues[1].count() }
        return null
    }

    @HandleEvent(onlyOnSkyblock = true)
    fun onToolTip(event: ToolTipEvent) {
        if (!config.enabled) return
        val lore = event.lines.drop(1).map { it.removeColor().trim() }
        // The essence in the "Cost" part of the description
        var cost: Pair<String, Long>? = null
        val costIndex = lore.indexOfFirst { it == "Cost" || it == "Cost:" }
        if (costIndex >= 0) {
            for (line in lore.drop(costIndex + 1)) {
                if (line.isEmpty()) break
                costIn(line)?.let { cost = it }
            }
        }
        val balance = if (cost == null) lore.firstNotNullOfOrNull { ownedPatterns[1].find(it) } else null
        cost?.let { (type, amount) ->
            if (amount <= 0) return@let
            val id = "ESSENCE_${type.uppercase()}"
            val instant = ItemPriceApi.bazaarSellOffer(id) ?: return@let
            val order = ItemPriceApi.bazaarBuyOrder(id)
            event.addLine("")
            event.addLine("§d$type Essence §7cost: §6${(instant * amount).shortFormat()} §8(instant buy)")
            if (order != null) event.addLine("§7With a buy order: §6${((order + 0.1) * amount).shortFormat()}")
            val have = lore.firstNotNullOfOrNull { ownedIn(it)?.takeIf { o -> o.first == type }?.second } ?: owned[type]
            if (have != null) {
                val missing = amount - have
                if (missing > 0) {
                    event.addLine("§7Missing §d${missing.addSeparators()}§7: §6${(instant * missing).shortFormat()} §8(instant buy)")
                } else {
                    event.addLine("§aYou have enough essence.")
                }
            }
        }
        balance?.let { match ->
            val type = match.groupValues[1]
            val amount = match.groupValues[2].count()
            val order = ItemPriceApi.bazaarBuyOrder("ESSENCE_${type.uppercase()}") ?: return@let
            event.addLine("§7Your $type Essence is worth §6${(order * amount).shortFormat()} §8(instant sell)")
        }
    }
}
