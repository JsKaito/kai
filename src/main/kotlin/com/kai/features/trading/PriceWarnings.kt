package com.kai.features.trading

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.data.InventoryData
import com.kai.data.ItemPriceApi
import com.kai.data.PriceHistory
import com.kai.events.inventory.SlotClickEvent
import com.kai.events.inventory.ToolTipEvent
import com.kai.features.qol.ItemValueCalculator
import com.kai.features.qol.RawCraftCost
import com.kai.module.KaiModule
import com.kai.ui.anim.CutsceneSound
import com.kai.utils.ChatUtils
import com.kai.utils.ItemUtils.getCleanLore
import com.kai.utils.ItemUtils.getCleanName
import com.kai.utils.ItemUtils.getInternalName
import com.kai.utils.StringUtils.removeColor
import net.minecraft.client.Minecraft
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.item.ItemStack

/**
 * Warnings before a price that is probably a mistake. The click is held until it is made again with Ctrl:
 * - a new BIN auction far below the lowest BIN or the raw craft cost of the item ("Confirm BIN Auction")
 * - a BIN purchase ("Confirm Purchase") or an instant buy on the bazaar well above the usual price. Items whose
 *   enchantments, reforges or upgrades add value are not checked: their lowest BIN says nothing about them.
 */
@KaiModule
object PriceWarnings {
    private val config get() = Kai.config.auctionHouse

    /** A listing below this part of the usual price, or a purchase above this many times it, is warned about. */
    private const val LOW_LISTING = 0.5
    private const val OVERPAY = 1.5

    private val listingPricePattern = Regex("""^(?:Item price|Buy it now|Price): ([\d,]+) coins""")
    private val costPattern = Regex("""^(?:Cost|Price): ([\d,]+) coins""")
    private val unitPattern = Regex("""^(?:Price per unit|Per unit): ([\d,.]+) coins""")
    private var lastWarning = 0L

    private val title get() = InventoryData.openInventoryName?.removeColor()?.trim().orEmpty()

    /** Why clicking [stack] is probably a mistake, or null. */
    private fun reason(stack: ItemStack): String? = when (title) {
        "Confirm BIN Auction" -> if (config.warnLowListing && isConfirm(stack)) lowListing() else null
        "Confirm Purchase" -> if (config.warnOverpay && isConfirm(stack)) overpay(stack) else null
        else -> if (config.warnOverpay) instantBuy(stack) else null
    }

    private fun isConfirm(stack: ItemStack) = stack.getCleanName().trim().startsWith("Confirm")

    /** The item of the menu: the first one with a SkyBlock id. */
    private fun menuItem(): ItemStack? = InventoryData.openInventoryItems.values.firstOrNull { it.getInternalName() != null }

    private fun menuNumber(pattern: Regex): Double? = InventoryData.openInventoryItems.values.firstNotNullOfOrNull { stack ->
        stack.getCleanLore().firstNotNullOfOrNull { pattern.find(it.trim()) }?.groupValues?.get(1)?.replace(",", "")?.toDoubleOrNull()
    }

    private fun lowListing(): String? {
        val item = menuItem() ?: return null
        val id = item.getInternalName() ?: return null
        val price = menuNumber(listingPricePattern) ?: return null
        val count = item.count.coerceAtLeast(1)
        val lbin = ItemPriceApi.lowestBin(id)
        val craft = RawCraftCost.craftCost(id, RawCraftCost.Mode.BUY_ORDER)?.cost
        val (what, reference) = listOfNotNull(lbin?.let { "lowest BIN" to it }, craft?.let { "raw craft cost" to it })
            .maxByOrNull { it.second } ?: return null
        val total = reference * count
        if (price >= total * LOW_LISTING) return null
        return "Listed for ${coins(price)}, under half its $what (${coins(total)})."
    }

    private fun overpay(confirm: ItemStack): String? {
        val price = confirm.getCleanLore().firstNotNullOfOrNull { costPattern.find(it.trim()) }?.groupValues?.get(1)
            ?.replace(",", "")?.toDoubleOrNull() ?: menuNumber(costPattern) ?: return null
        val item = InventoryData.openInventoryItems.values.firstOrNull { it !== confirm && it.getInternalName() != null } ?: return null
        val id = item.getInternalName() ?: return null
        // Enchantments, reforges, stars...: worth more than the plain item
        if ((ItemValueCalculator.calculate(item)?.extras ?: 0.0) >= 1) return null
        val lbin = ItemPriceApi.lowestBin(id) ?: return null
        val total = lbin * item.count.coerceAtLeast(1)
        if (price <= total * OVERPAY) return null
        return "It costs ${coins(price)}, ${percent(price, total)} more than its lowest BIN (${coins(total)})."
    }

    private fun instantBuy(stack: ItemStack): String? {
        val menu = BazaarContext.menu
        if (menu != BazaarContext.Menu.INSTANT_BUY && menu != BazaarContext.Menu.CONFIRM_INSTANT_BUY) return null
        val unit = stack.getCleanLore().firstNotNullOfOrNull { unitPattern.find(it.trim()) }?.groupValues?.get(1)
            ?.replace(",", "")?.toDoubleOrNull() ?: return null
        val product = BazaarContext.productId ?: return null
        val usual = PriceHistory.bazaar(product)?.buy ?: return null
        if (usual <= 0 || unit <= usual * OVERPAY) return null
        return "It costs ${coins(unit)} each, ${percent(unit, usual)} more than its 5-day average (${coins(usual)})."
    }

    private fun percent(price: Double, usual: Double) = "${((price / usual - 1) * 100).toInt()}%"

    private fun coins(value: Double) = BazaarContext.coins(value)

    @HandleEvent(onlyOnSkyblock = true)
    fun onToolTip(event: ToolTipEvent) {
        val reason = reason(event.itemStack) ?: return
        event.addLine("")
        event.addLine("§c⚠ Price warning")
        event.addLine("§7$reason")
        event.addLine("§eHold Ctrl while clicking to go on anyway.")
    }

    @HandleEvent(onlyOnSkyblock = true)
    fun onClick(event: SlotClickEvent) {
        val stack = event.item ?: return
        if (event.slot?.container is net.minecraft.world.entity.player.Inventory) return
        if (Minecraft.getInstance().hasControlDown()) return
        val reason = reason(stack) ?: return
        event.cancel()
        val now = System.currentTimeMillis()
        if (now - lastWarning < 1_000) return
        lastWarning = now
        ChatUtils.chat("§c⚠ Price warning: §7$reason §eHold Ctrl while clicking to go on anyway.")
        CutsceneSound.play(SoundEvents.NOTE_BLOCK_BASS.value(), 0.6f, 1f)
    }
}
