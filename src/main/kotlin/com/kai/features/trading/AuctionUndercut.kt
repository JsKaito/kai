package com.kai.features.trading

import com.google.gson.annotations.Expose
import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.data.ProfileStorageData
import com.kai.events.chat.ChatMessageEvent
import com.kai.events.inventory.InventoryEvent
import com.kai.events.inventory.InventoryOpenEvent
import com.kai.events.inventory.InventoryUpdatedEvent
import com.kai.events.inventory.ToolTipEvent
import com.kai.events.minecraft.SecondPassedEvent
import com.kai.events.render.SlotBackgroundEvent
import com.kai.utils.StringUtils.removeColor
import com.kai.module.KaiModule
import com.kai.ui.anim.CutsceneSound
import com.kai.utils.ApiUtils
import com.kai.utils.ChatUtils
import com.kai.utils.ItemUtils.getCleanLore
import com.kai.utils.ItemUtils.getCleanName
import com.kai.utils.ItemUtils.getInternalName
import com.kai.utils.ItemUtils.getItemUuid
import com.kai.utils.ItemUtils.getSkyBlockId
import com.kai.utils.StringUtils.addSeparators
import com.kai.utils.StringUtils.shortFormat
import com.kai.utils.compat.McCompat
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.item.ItemStack
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Warns when one of your BIN auctions is undercut: someone lists the same item (same id and rarity) for less.
 *
 * Your auctions are read from the "Manage Auctions" menu (every BIN auction there, with its "Buy it now" price and the
 * item's uuid), and added when you create one ("BIN Auction started for ...!", with the price read from the create
 * menu). Sold auctions leave the list with the "[Auction] ... bought ..." message or the next time the menu is opened.
 *
 * Every minute each auction is compared with the 10 cheapest active BINs of its item and rarity on Coflnet
 * (yours are skipped): the ones below your price are the undercuts. The rarity is asked to Coflnet, not filtered
 * after: its 10 cheapest of every rarity can all be of a cheaper one (a Mythic pet among Common ones). Its description in Manage Auctions shows the
 * result; nothing is said in chat.
 */
@KaiModule
object AuctionUndercut {
    private val config get() = Kai.config.auctionHouse

    private const val ACTIVE_BINS_URL = "https://sky.coflnet.com/api/auctions/tag/%s/active/bin"
    private const val REQUEST_GAP_MS = 500L
    private const val CHECK_INTERVAL_MS = 60_000L

    /** Coflnet returns the 10 cheapest: with 10 cheaper than yours there may be more. */
    private const val MAX_LISTED = 10

    class Auction {
        @Expose var name: String = ""

        /** The Coflnet tag of the item: its SkyBlock id, or PET_<TYPE> for pets. */
        @Expose var tag: String = ""

        /** COMMON, RARE, LEGENDARY... (empty when unknown: then any rarity counts). */
        @Expose var tier: String = ""
        @Expose var itemUuid: String = ""
        @Expose var price: Long = 0

        /** Null until the first check. */
        @Expose var wasLowest: Boolean? = null
        @Expose var cheaper: Int = 0
        @Expose var cheapest: Long = 0
        @Expose var notified: Boolean = false
        @Expose var checkedAt: Long = 0

        /** The last check could not reach Coflnet: shown in the tooltip until one works. */
        var failed: Boolean = false
    }

    private val auctions get() = ProfileStorageData.profileSpecific?.ownAuctions

    private val rarities = listOf("COMMON", "UNCOMMON", "RARE", "EPIC", "LEGENDARY", "MYTHIC", "DIVINE", "SPECIAL", "VERY SPECIAL", "ULTIMATE")
    private val rarityPattern = Regex("^(?:a )?(?:SHINY )?(VERY SPECIAL|COMMON|UNCOMMON|RARE|EPIC|LEGENDARY|MYTHIC|DIVINE|SPECIAL|ULTIMATE)\\b")
    private val buyItNowPattern = Regex("^Buy it now: ([\\d,]+) coins")
    private val createPricePattern = Regex("^(?:Item price|Buy it now|Price): ([\\d,]+) coins")
    private val startedPattern = Regex("^BIN Auction started for (.+?)!")
    private val soldPattern = Regex("^\\[Auction] .+? bought (.+?) for ([\\d,]+) coins")

    private val manageTitles = setOf("Manage Auctions", "BIN Auction View")
    private val createTitles = setOf("Create BIN Auction", "Confirm BIN Auction")

    /** The item and price seen in the create menu, kept until the "started" message confirms it. */
    private var pending: Auction? = null

    private val worker = Executors.newSingleThreadExecutor { Thread(it, "Kai-AuctionUndercut").apply { isDaemon = true } }

    @Volatile
    private var checking = false
    private var lastCheck = 0L

    // ---- Reading your auctions

    @HandleEvent(onlyOnSkyblock = true)
    fun onInventoryOpen(event: InventoryOpenEvent) = readMenu(event, full = true)

    @HandleEvent(onlyOnSkyblock = true)
    fun onInventoryUpdated(event: InventoryUpdatedEvent) = readMenu(event, full = false)

    private fun readMenu(event: InventoryEvent, full: Boolean) {
        val title = event.cleanInventoryName.trim()
        when {
            title == "Manage Auctions" -> readManage(event.items.values, full)
            title in createTitles -> readCreate(event.items.values)
        }
    }

    /** Every BIN auction of the menu; with [full], the ones not there anymore leave the list. */
    private fun readManage(items: Collection<ItemStack>, full: Boolean) {
        val list = auctions ?: return
        val seen = mutableListOf<Auction>()
        for (stack in items) {
            val lore = stack.getCleanLore()
            val price = lore.firstNotNullOfOrNull { buyItNowPattern.find(it.trim()) }?.groupValues?.get(1)?.replace(",", "")?.toLongOrNull()
                ?: continue
            if (lore.any { it.trim().let { line -> line == "Status: Sold!" || line == "Status: Expired!" } }) continue
            val auction = auctionOf(stack, lore, price) ?: continue
            val old = list.firstOrNull { it.matches(auction) }
            if (old == null || old.price != price) lastCheck = 0
            seen += old?.also { it.price = price } ?: auction
        }
        if (!full && seen.isEmpty()) return
        val kept = if (full) seen else (list.filter { old -> seen.none { it === old } } + seen).distinct()
        list.clear()
        list += kept
    }

    private fun readCreate(items: Collection<ItemStack>) {
        var item: ItemStack? = null
        var price: Long? = null
        for (stack in items) {
            val lore = stack.getCleanLore()
            lore.firstNotNullOfOrNull { createPricePattern.find(it.trim()) }?.let { price = it.groupValues[1].replace(",", "").toLongOrNull() }
            if (item == null && stack.getSkyBlockId() != null && stack.getItemUuid() != null) item = stack
        }
        val stack = item ?: return
        val value = price ?: return
        pending = auctionOf(stack, stack.getCleanLore(), value)
    }

    private fun auctionOf(stack: ItemStack, lore: List<String>, price: Long): Auction? {
        val internal = stack.getInternalName() ?: return null
        val id = stack.getSkyBlockId() ?: return null
        val pet = id == "PET"
        // Books, runes, shards: Coflnet's tag mixes every level, the count would be wrong
        if (';' in internal && !pet) return null
        return Auction().apply {
            name = stack.getCleanName()
            tag = if (pet) "PET_" + internal.substringBefore(';') else id
            tier = if (pet) rarities.getOrElse(internal.substringAfter(';').toIntOrNull() ?: -1) { "" } else rarityOf(lore)
            itemUuid = stack.getItemUuid() ?: ""
            this.price = price
        }
    }

    /** The item of [stack] as Coflnet knows it (tag and rarity), or null when its price can't be looked up. */
    fun itemOf(stack: ItemStack): Auction? = auctionOf(stack, stack.getCleanLore(), 0)

    private fun rarityOf(lore: List<String>): String =
        lore.firstNotNullOfOrNull { rarityPattern.find(it.trim())?.groupValues?.get(1) } ?: ""

    private fun Auction.matches(other: Auction): Boolean =
        if (itemUuid.isNotEmpty() || other.itemUuid.isNotEmpty()) itemUuid == other.itemUuid
        else tag == other.tag && price == other.price

    @HandleEvent(onlyOnSkyblock = true)
    fun onChat(event: ChatMessageEvent) {
        val message = event.cleanMessage.trim()
        startedPattern.find(message)?.let { match ->
            val auction = pending ?: return
            pending = null
            if (!auction.name.equals(match.groupValues[1].trim(), ignoreCase = true)) return
            val list = auctions ?: return
            list.removeAll { it.matches(auction) }
            list += auction
            lastCheck = 0
            return
        }
        soldPattern.find(message)?.let { match ->
            val name = match.groupValues[1].trim()
            val price = match.groupValues[2].replace(",", "").toLongOrNull()
            val list = auctions ?: return
            val sold = list.firstOrNull { it.name.equals(name, ignoreCase = true) && it.price == price }
                ?: list.firstOrNull { it.name.equals(name, ignoreCase = true) }
                ?: return
            list.remove(sold)
        }
    }

    // ---- Checking prices

    @HandleEvent(onlyOnSkyblock = true)
    fun onSecondPassed(event: SecondPassedEvent) {
        if (!config.undercutLore) return
        val list = auctions?.toList() ?: return
        if (list.isEmpty() || checking) return
        val now = System.currentTimeMillis()
        if (now - lastCheck < CHECK_INTERVAL_MS) return
        lastCheck = now
        checking = true
        val me = Minecraft.getInstance().user.profileId.toString().replace("-", "")
        worker.execute {
            try {
                for (auction in list) {
                    // One that fails must not stop the others
                    runCatching { check(auction, me) }.onFailure {
                        Kai.logger.warn("Undercut check of ${auction.name} failed", it)
                        Minecraft.getInstance().execute { auction.failed = true }
                    }
                    TimeUnit.MILLISECONDS.sleep(REQUEST_GAP_MS)
                }
            } finally {
                checking = false
            }
        }
    }

    private fun check(auction: Auction, me: String) {
        val rarity = if (auction.tier.isEmpty()) "" else "?Rarity=" + auction.tier.replace(' ', '_')
        val listed = ApiUtils.getJson(ACTIVE_BINS_URL.format(auction.tag) + rarity)?.takeIf { it.isJsonArray }?.asJsonArray
        if (listed == null) {
            Minecraft.getInstance().execute { auction.failed = true }
            return
        }
        val cheaper = mutableListOf<Long>()
        for (entry in listed) {
            val obj = entry.asJsonObject
            if (obj.get("auctioneerId")?.asString == me) continue
            if (auction.tier.isNotEmpty() && obj.get("tier")?.asString?.let { it != auction.tier.replace(' ', '_') } == true) continue
            val price = obj.get("startingBid")?.asDouble?.toLong() ?: continue
            val count = obj.get("count")?.asInt ?: 1
            if (count > 1) continue
            if (price < auction.price) cheaper += price
        }
        Minecraft.getInstance().execute { update(auction, cheaper.size, cheaper.minOrNull() ?: 0L, listed.size()) }
    }

    private fun update(auction: Auction, cheaper: Int, cheapest: Long, listed: Int) {
        auction.cheaper = cheaper
        auction.cheapest = cheapest
        auction.checkedAt = System.currentTimeMillis()
        auction.failed = false
        if (auction.wasLowest == null) auction.wasLowest = cheaper == 0
        if (cheaper == 0) {
            // Lowest again (the cheaper ones sold or were removed): warn again next time
            auction.wasLowest = true
            auction.notified = false
            return
        }
    }

    // ---- Sold auctions in green

    @HandleEvent(onlyOnSkyblock = true)
    fun onSlotBackground(event: SlotBackgroundEvent) {
        if (!config.highlightSold || event.slot.container is net.minecraft.world.entity.player.Inventory) return
        if (event.screen.title.string.removeColor().trim() !in manageTitles) return
        val stack = event.slot.item
        if (stack.isEmpty) return
        val sold = stack.getCleanLore().any { line ->
            line.trim().let { it == "Status: Sold!" || it.startsWith("Buyer:") }
        }
        if (sold) event.highlight(0x8055FF55.toInt())
    }

    // ---- Description in Manage Auctions

    @HandleEvent(onlyOnSkyblock = true)
    fun onToolTip(event: ToolTipEvent) {
        if (!config.undercutLore) return
        val title = McCompat.currentScreen()?.title?.string?.trim() ?: return
        if (title !in manageTitles) return
        val stack = event.itemStack
        val lore = stack.getCleanLore()
        val price = lore.firstNotNullOfOrNull { buyItNowPattern.find(it.trim()) }?.groupValues?.get(1)?.replace(",", "")?.toLongOrNull()
            ?: return
        if (lore.any { it.trim() == "Status: Sold!" || it.trim() == "Status: Expired!" }) return
        val auction = trackedAuction(stack, lore, price) ?: return
        event.addLine("")
        when {
            auction.failed && auction.checkedAt == 0L -> event.addLine("§8Couldn't check for undercuts, retrying…")
            auction.checkedAt == 0L -> event.addLine("§8Checking for undercuts…")
            auction.cheaper == 0 -> event.addLine("§a§lLOWEST BIN")
            else -> {
                val more = auction.cheaper >= MAX_LISTED
                val items = if (auction.cheaper == 1) "item" else "items"
                val by = "§8(-${coins((auction.price - auction.cheapest).toDouble())})"
                event.addLine("§c§lUNDERCUT §cby §e${auction.cheaper}${if (more) "+" else ""} §c$items $by")
                // The price line below shows this same live Lowest BIN; without it, it goes here
                if (!priceLineShown()) event.addLine("§7Lowest BIN: §6${coins(auction.cheapest)}")
            }
        }
    }

    private fun priceLineShown(): Boolean {
        val prices = Kai.config.inventory.itemPrices
        return prices.enabled && prices.lowestBin
    }

    private fun trackedAuction(stack: ItemStack, lore: List<String>, price: Long): Auction? {
        val probe = auctionOf(stack, lore, price) ?: return null
        return auctions?.firstOrNull { it.matches(probe) }
    }

    /**
     * The live Lowest BIN of one of your auctions in Manage Auctions, from the last undercut check: the cheapest other
     * BIN, or yours when nobody is cheaper. The price tooltip shows it instead of the smoothed Lowest BIN, so both
     * agree. Null for anything else.
     */
    fun liveLowestBin(stack: ItemStack): Long? {
        if (!config.undercutLore) return null
        val title = McCompat.currentScreen()?.title?.string?.trim() ?: return null
        if (title !in manageTitles) return null
        val lore = stack.getCleanLore()
        if (lore.any { it.trim() == "Status: Sold!" || it.trim() == "Status: Expired!" }) return null
        val price = lore.firstNotNullOfOrNull { buyItNowPattern.find(it.trim()) }?.groupValues?.get(1)?.replace(",", "")?.toLongOrNull()
            ?: return null
        val auction = trackedAuction(stack, lore, price) ?: return null
        if (auction.checkedAt == 0L) return null
        return if (auction.cheaper > 0) auction.cheapest else auction.price
    }

    private fun coins(value: Number): String =
        if (Kai.config.inventory.itemPrices.roundPrices) value.toDouble().shortFormat() else value.toLong().addSeparators()
}
