package com.kai.features.trading

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.data.BazaarMarket
import com.kai.events.inventory.SlotClickEvent
import com.kai.events.inventory.ToolTipEvent
import com.kai.module.KaiModule
import com.kai.ui.anim.CutsceneSound
import com.kai.utils.ChatUtils
import com.kai.utils.ItemUtils.getCleanLore
import com.kai.utils.ItemUtils.getCleanName
import net.minecraft.client.Minecraft
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.item.ItemStack

/**
 * Order protection, like BtrBz's: the confirm button of "Confirm Buy Order" / "Confirm Sell Offer" refuses a price that
 * is probably a mistake, unless Ctrl is held while clicking:
 * - a buy order at or above the lowest sell offer, or a sell offer at or below the highest buy order (an instant buy or
 *   sell would do the same, without waiting)
 * - a price that beats the best order of its side by more than the configured percent
 * - a sell offer below the NPC sell price of the item; also "Sell Instantly" when the best buy order pays less than
 *   an NPC
 * The confirm button's description says whether the order is safe and why not.
 */
@KaiModule
object BazaarProtection {
    private val config get() = Kai.config.bazaar.protection

    private val pricePattern = Regex("^Price per unit: ([\\d,.]+) coins")
    private val productPattern = Regex("^(?:Order|Selling): [\\d,]+x (.+)$")
    private var lastWarning = 0L

    private class Check(val buy: Boolean, val price: Double, val productId: String, val instant: Boolean = false)

    /** The order of the confirm button [stack], when it is one. */
    private fun checkOf(stack: ItemStack): Check? {
        if (!config.enabled) return null
        val menu = BazaarContext.menu
        if (menu == BazaarContext.Menu.PRODUCT) {
            // Sell Instantly pays the best buy order
            if (!config.blockBelowNpc || stack.getCleanName().trim() != "Sell Instantly") return null
            val product = BazaarContext.productId ?: return null
            val price = BazaarMarket.product(product)?.bestBuyOrder ?: return null
            return Check(false, price, product, instant = true)
        }
        if (menu != BazaarContext.Menu.CONFIRM_BUY && menu != BazaarContext.Menu.CONFIRM_SELL) return null
        val name = stack.getCleanName().trim()
        val buy = when (name) {
            "Buy Order" -> true
            "Sell Offer" -> false
            else -> return null
        }
        val lore = stack.getCleanLore().map { it.trim() }
        val price = lore.firstNotNullOfOrNull { pricePattern.find(it) }?.groupValues?.get(1)?.replace(",", "")?.toDoubleOrNull()
            ?: return null
        val product = lore.firstNotNullOfOrNull { productPattern.find(it) }?.groupValues?.get(1)?.let { BazaarContext.productIdOf(it) }
            ?: BazaarContext.productId
            ?: return null
        return Check(buy, price, product)
    }

    /** Why the order is blocked, or null when it is fine (or prices are not known yet). */
    private fun reason(check: Check): String? {
        val product = BazaarMarket.product(check.productId) ?: return null
        val bestBuy = product.bestBuyOrder
        val bestSell = product.bestSellOffer
        if (config.blockBelowNpc && !check.buy) {
            val npc = com.kai.data.ItemPriceApi.npcPrice(check.productId)
            if (npc != null && check.price < npc) {
                val what = if (check.instant) "An instant sell pays" else "Your sell offer is"
                return "$what ${BazaarContext.coins(check.price)} each, less than an NPC pays (${BazaarContext.coins(npc)})."
            }
        }
        if (check.instant) return null
        if (config.blockInstant) {
            if (check.buy && bestSell != null && check.price >= bestSell) {
                return "Your buy order (${BazaarContext.coins(check.price)}) is not below the lowest sell offer " +
                    "(${BazaarContext.coins(bestSell)}): an instant buy is cheaper."
            }
            if (!check.buy && bestBuy != null && check.price <= bestBuy) {
                return "Your sell offer (${BazaarContext.coins(check.price)}) is not above the highest buy order " +
                    "(${BazaarContext.coins(bestBuy)}): an instant sell pays more."
            }
        }
        if (config.blockBigUndercut) {
            val reference = if (check.buy) bestBuy else bestSell
            if (reference != null && reference > 0) {
                val beatBy = if (check.buy) check.price - reference else reference - check.price
                val percent = beatBy / reference * 100
                if (beatBy > 0.1 + 1e-9 && percent >= config.maxUndercut) {
                    val side = if (check.buy) "highest buy order" else "lowest sell offer"
                    return "It beats the $side (${BazaarContext.coins(reference)}) by ${BazaarContext.coins(beatBy)} " +
                        "(${"%.1f".format(percent)}%), more than your ${config.maxUndercut.toInt()}%."
                }
            }
        }
        return null
    }

    @HandleEvent(onlyOnSkyblock = true)
    fun onToolTip(event: ToolTipEvent) {
        val check = checkOf(event.itemStack) ?: return
        if (check.instant) {
            // Only said when it is a mistake
            reason(check)?.let { reason ->
                event.addLine("")
                event.addLine("§c✗ Below NPC price")
                wrap(reason).forEach { event.addLine("§7$it") }
                event.addLine("§eHold Ctrl while clicking to sell anyway.")
            }
            return
        }
        if (BazaarMarket.product(check.productId) == null) {
            event.addLine("")
            event.addLine("§8Order Protection: waiting for bazaar prices…")
            return
        }
        val reason = reason(check)
        event.addLine("")
        if (reason == null) {
            event.addLine("§a✓ Order Protection: Safe")
        } else {
            event.addLine("§c✗ Order Protection: Blocked")
            wrap(reason).forEach { event.addLine("§7$it") }
            event.addLine("§eHold Ctrl while clicking to place it anyway.")
        }
    }

    @HandleEvent(onlyOnSkyblock = true)
    fun onClick(event: SlotClickEvent) {
        val stack = event.item ?: return
        if (event.slot?.container is net.minecraft.world.entity.player.Inventory) return
        val check = checkOf(stack) ?: return
        val reason = reason(check) ?: return
        if (Minecraft.getInstance().hasControlDown()) return
        event.cancel()
        val now = System.currentTimeMillis()
        if (now - lastWarning < 1_000) return
        lastWarning = now
        ChatUtils.chat("§c${if (check.instant) "Sell" else "Order"} blocked: §7$reason §eHold Ctrl while clicking to ${if (check.instant) "sell" else "place it"} anyway.")
        CutsceneSound.play(SoundEvents.NOTE_BLOCK_BASS.value(), 0.6f, 1f)
    }

    private fun wrap(text: String, width: Int = 40): List<String> {
        val lines = mutableListOf<String>()
        var line = StringBuilder()
        for (word in text.split(' ')) {
            if (line.isNotEmpty() && line.length + word.length + 1 > width) {
                lines += line.toString()
                line = StringBuilder()
            }
            if (line.isNotEmpty()) line.append(' ')
            line.append(word)
        }
        if (line.isNotEmpty()) lines += line.toString()
        return lines
    }
}
