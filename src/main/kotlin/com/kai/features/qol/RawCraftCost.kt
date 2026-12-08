package com.kai.features.qol

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.data.CraftRecipes
import com.kai.data.ItemPriceApi
import com.kai.events.inventory.ToolTipEvent
import com.kai.module.KaiModule
import com.kai.utils.ItemUtils.getCleanLore
import com.kai.utils.ItemUtils.getInternalName
import com.kai.utils.StringUtils.addSeparators
import net.minecraft.client.Minecraft
import com.kai.utils.SkyBlockUtils

/**
 * What it costs to craft an item from scratch, like NEU's raw craft cost: its whole recipe tree (a Tier 5 minion takes
 * its materials and a Tier 4, which takes its own and a Tier 3...). Every ingredient is bought or crafted, whichever is
 * cheaper, with the bazaar's buy orders or with instant buys. The tooltip gets both totals, like SkyHanni;
 * with buy orders, ingredients sold on the bazaar are always bought as they are.
 */
@KaiModule
object RawCraftCost {
    private val config get() = Kai.config.inventory.itemPrices

    enum class Mode(val label: String) {
        BUY_ORDER("Buy Order"),
        INSTABUY("Instabuy"),
    }

    private class Best(val unit: Double, val crafted: Boolean, val complete: Boolean)

    /** A total, and whether every ingredient had a price. */
    class Total(val cost: Double, val complete: Boolean)

    private val rarityPattern = Regex("^(COMMON|UNCOMMON|RARE|EPIC|LEGENDARY|MYTHIC|DIVINE|SPECIAL|VERY SPECIAL)\\b")

    private val memo = Mode.entries.associateWith { mutableMapOf<String, Best?>() }

    /** The tooltip's Buy Order cost, where every ingredient sold on the bazaar is bought as it is. */
    private val directMemo = mutableMapOf<String, Best?>()
    private var memoAt = 0L
    private var memoVersion = -1

    @HandleEvent
    fun onToolTip(event: ToolTipEvent) {
        if (!SkyBlockUtils.inSkyBlock || !config.enabled || !config.rawCraftCost || ItemPriceApi.ironman) return
        val stack = event.itemStack
        if (stack.isEmpty) return
        val id = stack.getInternalName() ?: return
        CraftRecipes.load()
        if (CraftRecipes.recipes[id] == null || !ItemPriceApi.loaded) return
        // An item whose rarity depends on its recipe (Inferno Minion Fuels): the recipe of the rarity it has
        val rarity = stack.getCleanLore().asReversed().firstNotNullOfOrNull { rarityPattern.find(it.trim())?.groupValues?.get(1) }
        val recipe = rarity?.let { r -> CraftRecipes.all[id]?.firstOrNull { it.label.equals(r, ignoreCase = true) } } ?: CraftRecipes.recipes[id]
        val buyOrder = craftCost(id, Mode.BUY_ORDER, recipe) ?: return
        val instabuy = craftCost(id, Mode.INSTABUY, recipe) ?: return
        // One item, or the whole amount (stack, order, sack) while Shift is held, like the price lines.
        val amount = ItemPriceTooltip.amountOf(stack, stack.getCleanLore())
        val shift = config.stackOnShift && Minecraft.getInstance().hasShiftDown()
        val multiplier = if (shift) amount else 1
        val suffix = if (shift && amount > 1) " §7(${amount.addSeparators()}x)" else ""
        event.addLine("§6Raw Craft Cost (Instabuy): §e${price(instabuy, multiplier)}$suffix")
        event.addLine("§6Raw Craft Cost (Buy Order): §e${price(buyOrder, multiplier)}$suffix")
    }

    private fun price(total: Total, multiplier: Int) = (if (total.complete) "" else "≥ ") + ItemPriceTooltip.coins(total.cost * multiplier) +
        if (total.complete) "" else " §8(some prices unknown)"

    /** What it costs to craft one [id] from its recipe, buying or crafting each ingredient. Null without a recipe. */
    fun craftCost(id: String, mode: Mode, recipe: CraftRecipes.Recipe? = CraftRecipes.recipes[id]): Total? {
        refreshMemo()
        recipe ?: return null
        var total = 0.0
        var complete = true
        var any = false
        for ((ingredient, amount) in recipe.inputs) {
            val best = best(ingredient, mode, setOf(id), direct = mode == Mode.BUY_ORDER).first
            if (best == null) {
                complete = false
                continue
            }
            total += best.unit * amount
            complete = complete && best.complete
            any = true
        }
        if (!any) return null
        return Total(total / recipe.output, complete)
    }

    private fun refreshMemo() {
        val now = System.currentTimeMillis()
        if (now - memoAt < 10_000 && memoVersion == CraftRecipes.version) return
        memo.values.forEach { it.clear() }
        directMemo.clear()
        memoAt = now
        memoVersion = CraftRecipes.version
    }

    /** What one item costs bought on the market: the bazaar price of [mode], or the lowest BIN. */
    fun market(id: String, mode: Mode): Double? {
        if (ItemPriceApi.bazaarId(id) != null) {
            return when (mode) {
                Mode.BUY_ORDER -> ItemPriceApi.bazaarBuyOrder(id) ?: ItemPriceApi.bazaarSellOffer(id)
                Mode.INSTABUY -> ItemPriceApi.bazaarSellOffer(id) ?: ItemPriceApi.bazaarBuyOrder(id)
            }
        }
        return ItemPriceApi.lowestBin(id)
    }

    /**
     * The cheapest way to get one [id]: buying it or crafting it. Items already being crafted higher in the tree
     * ([path]) are only bought, so recipes that go in circles (a block and its 9 items) end. The second value says
     * whether that limit was hit, in which case the result is not remembered.
     */
    private fun best(id: String, mode: Mode, path: Set<String>, direct: Boolean = false): Pair<Best?, Boolean> {
        val cache = if (direct) directMemo else memo.getValue(mode)
        if (cache.containsKey(id)) return cache[id] to false
        val market = market(id, mode)
        // With buy orders in the tooltip, what the bazaar sells is always bought, never crafted
        if (direct && market != null && ItemPriceApi.bazaarId(id) != null) {
            val bought = Best(market, false, true)
            cache[id] = bought
            return bought to false
        }
        val recipe = CraftRecipes.recipes[id]
        var cyclic = false
        var craft: Best? = null
        if (recipe != null) {
            if (id in path) {
                cyclic = true
            } else {
                var total = 0.0
                var complete = true
                var any = false
                for ((ingredient, amount) in recipe.inputs) {
                    val (best, hit) = best(ingredient, mode, path + id, direct)
                    cyclic = cyclic || hit
                    if (best == null) {
                        complete = false
                        continue
                    }
                    total += best.unit * amount
                    complete = complete && best.complete
                    any = true
                }
                if (any) craft = Best(total / recipe.output, true, complete)
            }
        }
        val result = when {
            market == null -> craft
            craft != null && craft.complete && craft.unit < market -> craft
            else -> Best(market, false, true)
        }
        if (!cyclic) cache[id] = result
        return result to cyclic
    }

    /** Whether crafting [id] is cheaper than buying it, with [path] the items being crafted above it (for the Craft Helper). */
    fun cheaperToCraft(id: String, mode: Mode, path: Set<String>): Boolean {
        refreshMemo()
        return best(id, mode, path).first?.crafted == true
    }
}
