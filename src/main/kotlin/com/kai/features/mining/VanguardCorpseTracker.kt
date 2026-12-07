package com.kai.features.mining

import com.kai.utils.tracker.TrackerEditScreen
import com.google.gson.annotations.Expose
import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.api.minecraft.RenderEvents
import com.kai.config.ConfigManager
import com.kai.config.features.mining.VanguardCorpseTrackerConfig
import com.kai.data.PartyApi
import com.kai.data.ItemPriceApi
import com.kai.data.ItemAddManager
import com.kai.data.PartyInvites
import com.kai.data.ProfileStorageData
import com.kai.data.ScoreboardData
import com.kai.data.repo.RepoManager
import com.kai.events.RepositoryReloadEvent
import com.kai.events.chat.ChatMessageEvent
import com.kai.events.minecraft.WorldChangeEvent
import com.kai.utils.DelayedRun
import com.kai.features.mining.cutscene.CorpseHaul
import com.kai.features.mining.cutscene.LootItem
import com.kai.features.mining.cutscene.LootTier
import com.kai.features.mining.cutscene.VanguardCutscene
import com.kai.events.render.GuiRenderEvent
import com.kai.events.render.InventoryRenderEvent
import com.kai.module.KaiModule
import com.kai.test.command.ErrorManager
import com.kai.ui.ItemIcons
import com.kai.ui.OverlayCell
import com.kai.ui.OverlayLine
import com.kai.utils.ChatUtils
import com.kai.utils.RegexUtils.groupOrNull
import com.kai.utils.RegexUtils.matchMatcher
import com.kai.utils.RegexUtils.matches
import com.kai.utils.SimpleTimeMark
import com.kai.utils.SkyBlockUtils
import com.kai.utils.StringUtils.addSeparators
import com.kai.utils.StringUtils.compactFormat
import com.kai.utils.StringUtils.parseNumber
import com.kai.utils.repopatterns.RepoPattern
import com.kai.utils.tracker.ItemTracker
import com.kai.utils.tracker.ItemTrackerData
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Profit tracker for Vanguard Corpses in Glacite Mineshafts, working like SkyHanni's Corpse Tracker.
 *
 * When a corpse is opened Hypixel lists the loot in chat:
 * ```
 *   VANGUARD CORPSE LOOT!
 *     ☠ Flawless Onyx Gemstone x2
 *     Enchanted Book (Ice Cold I)
 * ▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬
 * ```
 * Every item of the loot table (constants/VanguardCorpseItems.json) is added; Glacite Powder is not an item and
 * is skipped. Each corpse costs one Skeleton Key, valued at its bazaar price, unless the Resourceful perk saved it.
 * No time is tracked.
 */
@KaiModule
object VanguardCorpseTracker {
    private val config get() = Kai.config.mining.vanguardCorpseTracker

    // REGEX-TEST: "  VANGUARD CORPSE LOOT! "
    private val lootStartPattern by RepoPattern.pattern("mining.corpse.loot.start", " *(?<type>[A-Z]+) CORPSE LOOT! ?")

    // REGEX-TEST: "▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"
    private val lootEndPattern by RepoPattern.pattern("mining.corpse.loot.end", "▬{64}")

    // REGEX-TEST: "    ☠ Flawless Onyx Gemstone x2"
    // REGEX-TEST: "    Enchanted Book (Ice Cold I)"
    private val lootItemPattern by RepoPattern.pattern(
        "mining.corpse.loot.item",
        " {4}(?:[^A-Za-z0-9(] )?(?<name>.+?)(?: x(?<amount>[\\d,]+))?",
    )

    // REGEX-TEST: LUCKY! Your Resourceful perk saved your key from being consumed!
    private val resourcefulPattern by RepoPattern.pattern(
        "mining.corpse.resourceful",
        "LUCKY! Your Resourceful perk saved your key from being consumed!",
    )

    private const val ITEMS_FILE = "VanguardCorpseItems"
    private const val VANGUARD = "VANGUARD"
    private const val GLACITE_MINESHAFT = "mineshaft"

    /** constants/VanguardCorpseItems.json: the loot table, from the wiki. */
    class ItemsJson {
        class Item {
            @Expose val id: String = ""
            @Expose val name: String = ""
            @Expose val amount: String = ""
            @Expose val weight: String = ""

            /** COMMON, UNCOMMON, LEGENDARY or SPECIAL: how the cutscene shows it. */
            @Expose val tier: String = "COMMON"

            /** How rare the drop is per corpse, shown by the animation, like "1 in 108". */
            @Expose val chance: String? = null
        }

        @Expose val source: String = ""
        @Expose val key: String = "SKELETON_KEY"
        @Expose val items: List<Item> = emptyList()
    }

    class Data : ItemTrackerData() {
        @Expose
        var vanguardsOpened: Long = 0

        /** Skeleton Keys spent: one per corpse, minus the ones the Resourceful perk saved. */
        @Expose
        var keysUsed: Long = 0

        /** Warps paid for in a trade (see [warpPaymentCoins]) and the coins given for them. */
        @Expose
        var warpsPaid: Long = 0

        @Expose
        var paidForWarps: Double = 0.0

        override fun reset() {
            super.reset()
            vanguardsOpened = 0
            keysUsed = 0
            warpsPaid = 0
            paidForWarps = 0.0
        }
    }

    // ---- Paying for warps ----

    // REGEX-TEST: Trade completed with [MVP+] Spexyy!
    private val tradeCompletedPattern by RepoPattern.pattern(
        "mining.corpse.trade.completed",
        "Trade completed with (?:\\[[^]]+] )?(?<name>\\w{1,16})!",
    )

    // REGEX-TEST: - 2M coins
    // REGEX-TEST: — 1.9M coins
    private val tradeCoinsGivenPattern by RepoPattern.pattern(
        "mining.corpse.trade.coins.given",
        "\\s*[-−—–]\\s*(?<coins>[\\d.,]+[kKmMbB]?) [Cc]oins\\s*",
    )

    private var lastTradeCompleted = SimpleTimeMark.farPast()

    /**
     * The coins paid per warp from the config, or null when it is empty or cannot be read. Numbers are in millions
     * unless they are big (a plain 1900000 is coins): "1M", "1.9M", "1,9m", "2" and "1,900,000" all work.
     */
    fun warpPaymentCoins(text: String = config.warpPayment): Double? {
        var clean = text.trim().lowercase().replace(" ", "").removeSuffix("coins")
        if (clean.isEmpty()) return null
        val multiplier = when (clean.last()) {
            'k' -> 1_000.0
            'm' -> 1_000_000.0
            'b' -> 1_000_000_000.0
            else -> null
        }
        if (multiplier != null) clean = clean.dropLast(1)
        // "1,900,000" groups thousands; "1,9" is a decimal comma
        clean = if (Regex("\\d{1,3}(,\\d{3})+").matches(clean)) clean.replace(",", "") else clean.replace(',', '.')
        val number = clean.toDoubleOrNull()?.takeIf { it > 0 } ?: return null
        return number * (multiplier ?: if (number < 1_000) 1_000_000.0 else 1.0)
    }

    /** Who the last completed trade was with, and when. */
    private var tradePartner: String? = null

    /**
     * "Trade completed with [MVP+] Someone!" and then "- 2M coins": when the coins given are what is paid per warp,
     * and Someone invited the player to a party in the last 10 minutes (the one warping them), they count as Paid
     * for Warps. Hypixel writes the coins short (1.9M), so a small difference is allowed.
     */
    private fun onTradeLine(line: String) {
        tradeCompletedPattern.matchMatcher(line) {
            lastTradeCompleted = SimpleTimeMark.now()
            tradePartner = group("name")
        }?.let { return }
        if (lastTradeCompleted.passedSince() > 2.seconds) return
        val given = tradeCoinsGivenPattern.matchMatcher(line) { group("coins").parseNumber() } ?: return
        val warp = warpPaymentCoins() ?: return
        if (kotlin.math.abs(given - warp) > warp * 0.02) return
        val partner = tradePartner ?: return
        if (!PartyInvites.invitedBy(partner, 10.minutes)) return
        lastTradeCompleted = SimpleTimeMark.farPast()
        tracker.modify {
            it.warpsPaid++
            it.paidForWarps += given
        }
        ChatUtils.chat("§7Counted §c${given.compactFormat()} coins §7paid to §f$partner §7for a warp in the Vanguard tracker.")
        // Only when the one paid leads the party: paying someone else (a player left behind) keeps the player in it
        if (config.leavePartyAfterPaying && PartyApi.leader.equals(partner, ignoreCase = true)) {
            // The message of the config first, if there is one
            val message = config.leaveMessage.trim()
            if (message.isNotEmpty()) {
                DelayedRun.runDelayed(300.milliseconds) { ChatUtils.sendMessageToServer("/pc $message") }
                DelayedRun.runDelayed(900.milliseconds) { ChatUtils.sendMessageToServer("/p leave") }
            } else {
                DelayedRun.runDelayed(500.milliseconds) { ChatUtils.sendMessageToServer("/p leave") }
            }
        }
    }

    private val tracker = ItemTracker(
        totalData = { ProfileStorageData.profileSpecific?.vanguardCorpseTracker },
        createData = ::Data,
    )

    /** Item name as written in the loot message -> item id. */
    private var itemIds: Map<String, String> = emptyMap()

    /** Item id -> its rarity in the cutscene. */
    private var itemTiers: Map<String, LootTier> = emptyMap()

    /** Item id -> its chance per corpse, for the animation. */
    private var itemChances: Map<String, String> = emptyMap()
    private var keyId = "SKELETON_KEY"

    /** Opens the item editor. */
    fun openEditor() = TrackerEditScreen.open(
        "Vanguard Corpse Tracker",
        TrackerEditScreen.Page("Vanguard", { itemIds.values }, { tracker.total }),
    )

    init {
        loadItems()
    }

    private fun loadItems() {
        val json = RepoManager.getConstant<ItemsJson>(ITEMS_FILE)
        if (json == null || json.items.isEmpty()) {
            ErrorManager.logErrorWithData("No Vanguard Corpse items found in $ITEMS_FILE.json")
            return
        }
        itemIds = json.items.associate { it.name to it.id }
        itemTiers = json.items.associate { it.id to LootTier.fromName(it.tier) }
        itemChances = json.items.mapNotNull { item -> item.chance?.let { item.id to it } }.toMap()
        keyId = json.key
        Kai.logger.info("Loaded ${itemIds.size} Vanguard Corpse items")
    }

    @HandleEvent
    fun onRepoReload(event: RepositoryReloadEvent) = loadItems()

    // State while the lines of one loot message are arriving
    private var lootType: String? = null
    private val loot = mutableListOf<Pair<String, Int>>()
    private var keySaved = false

    /**
     * Whether the chat is hidden from the moment the loot message starts arriving until the reveal, so it does not
     * give the loot away. The message itself is never held back or changed: every other mod (SkyHanni's corpse
     * tracker and profit message, for one) reads it as usual, and it is already in chat when the cutscene ends.
     */
    private fun hideChatBeforeReveal() =
        VanguardCutscene.isEnabled

    @HandleEvent
    fun onChat(event: ChatMessageEvent) {
        // Warps are paid anywhere in SkyBlock, usually before going into the mineshaft
        if (SkyBlockUtils.inSkyBlock && config.enabled) event.cleanMessage.lines().forEach(::onTradeLine)
        if (!SkyBlockUtils.inSkyBlock || SkyBlockUtils.currentIsland != GLACITE_MINESHAFT) return
        val message = event.cleanMessage

        if (resourcefulPattern.matches(message)) {
            keySaved = true
            return
        }
        lootStartPattern.matchMatcher(message) {
            lootType = group("type")
            loot.clear()
            // Hide the chat right away, before the items arrive; the cutscene keeps it hidden until the reveal
            if (lootType == VANGUARD && hideChatBeforeReveal()) RenderEvents.hideChatFor(CHAT_HIDE_MILLIS)
            return
        }
        val type = lootType ?: return

        if (lootEndPattern.matches(message)) {
            val finished = loot.toList()
            // Like SkyHanni: the Resourceful message can come right after the separator, in the same tick, so the
            // corpse is counted on the next tick, when it is known whether the key was saved
            DelayedRun.runNextTick {
                if (type == VANGUARD) addCorpse(finished, keyConsumed = !keySaved)
                else OTHER_CORPSES[type]?.let { sendOtherCorpseProfit(it, finished, keyConsumed = !keySaved) }
                keySaved = false
            }
            lootType = null
            loot.clear()
            return
        }
        lootItemPattern.matchMatcher(message) {
            val amount = groupOrNull("amount")?.replace(",", "")?.toIntOrNull() ?: 1
            loot += group("name").trim() to amount
        }
    }

    /** A new island or server: nothing half-read carries over to the next corpse. */
    @HandleEvent
    fun onWorldChange(event: WorldChangeEvent) {
        lootType = null
        loot.clear()
        keySaved = false
    }

    /** How long the chat stays hidden after the loot header if no cutscene takes over (the message never ended). */
    private const val CHAT_HIDE_MILLIS = 3000L


    private fun addCorpse(items: List<Pair<String, Int>>, keyConsumed: Boolean) {
        // Item name -> (id, amount); Glacite Powder and other non-item rewards have no id and are skipped
        val known = items.mapNotNull { (name, amount) ->
            val id = itemIds[name]
            id?.let { Triple(name, it, amount) }
        }

        val source = ItemPriceApi.source
        val haul = CorpseHaul(
            items = known.map { (name, id, amount) ->
                val value = (ItemPriceApi.getPrice(id, source) ?: 0.0) * amount
                LootItem(id, name, amount, value, itemTiers[id] ?: LootTier.COMMON, itemChances[id])
            },
            keySaved = !keyConsumed,
            keyCost = ItemPriceApi.getPrice(keyId, source) ?: 0.0,
        )
        // The profit message and the tracker wait for the cutscene's reveal
        val reveal = {
            sendCorpseProfit(haul)
            addToTracker(known, keyConsumed)
        }
        if (!VanguardCutscene.isEnabled) return reveal()
        VanguardCutscene.play(haul, reveal)
    }

    /** The other corpses: only a profit message in chat, never tracked. Lapis needs no key. */
    private class OtherCorpse(val displayName: String, val keyId: String?, val keyName: String)

    private val OTHER_CORPSES = mapOf(
        "LAPIS" to OtherCorpse("§9Lapis", null, ""),
        "UMBER" to OtherCorpse("§6Umber", "UMBER_KEY", "Umber Key"),
        "TUNGSTEN" to OtherCorpse("§7Tungsten", "TUNGSTEN_KEY", "Tungsten Key"),
    )

    private fun sendOtherCorpseProfit(corpse: OtherCorpse, items: List<Pair<String, Int>>, keyConsumed: Boolean) {
        val source = ItemPriceApi.source
        val loot = items.mapNotNull { (name, amount) ->
            val id = itemIds[name] ?: lootNameToId(name)
            val price = ItemPriceApi.getPrice(id, source)
            price?.let { LootItem(id, name, amount, it * amount, LootTier.COMMON, null) }
        }
        val keyCost = corpse.keyId?.let { ItemPriceApi.getPrice(it, source) } ?: 0.0
        val haul = CorpseHaul(loot, keySaved = corpse.keyId != null && !keyConsumed, keyCost = keyCost)
        sendCorpseProfit(haul, corpse.displayName, corpse.keyName)
    }

    private val romanNumerals = mapOf("I" to 1, "II" to 2, "III" to 3, "IV" to 4, "V" to 5, "VI" to 6, "VII" to 7)
    private val gemstonePattern = Regex("(Rough|Flawed|Fine|Flawless|Perfect) (\\w+) Gemstone")
    private val bookPattern = Regex("Enchanted Book \\((.+) ([IVX]+)\\)")

    /** "Fine Onyx Gemstone" -> FINE_ONYX_GEM, "Enchanted Book (Lapidary I)" -> LAPIDARY;1, else NAME_IN_CAPS. */
    private fun lootNameToId(name: String): String {
        gemstonePattern.matchEntire(name)?.let { return "${it.groupValues[1]}_${it.groupValues[2]}_GEM".uppercase() }
        bookPattern.matchEntire(name)?.let { match ->
            val level = romanNumerals[match.groupValues[2]] ?: return@let
            return "${match.groupValues[1].uppercase().replace(" ", "_")};$level"
        }
        return ItemAddManager.nameToId(name)
    }

    private fun addToTracker(known: List<Triple<String, String, Int>>, keyConsumed: Boolean) {
        if (!config.enabled) return
        tracker.modify {
            it.vanguardsOpened++
            if (keyConsumed) it.keysUsed++
        }
        for ((name, id, amount) in known) tracker.addItem(id, "§f$name", amount)
    }

    /**
     * Like SkyHanni's "Profit for Vanguard Corpse" message, without a prefix:
     * "Profit for Vanguard Corpse: 589M". Hovering shows each item with its value and the key cost.
     */
    fun sendCorpseProfit(haul: CorpseHaul, corpse: String = "§fVanguard", keyName: String = "Skeleton Key") {
        val lines = mutableListOf<Pair<Component, Double>>()
        for (item in haul.items) {
            val line = Component.literal("§eFound §f${item.amount.addSeparators()}x ${item.name} §7(")
                .append(ItemTracker.coinsComponent(item.value))
                .append(Component.literal("§7)"))
            lines += line to item.value
        }
        if (!haul.keySaved && keyName.isNotEmpty()) {
            val line = Component.literal("§cCost: §f$keyName §7(")
                .append(ItemTracker.coinsComponent(-haul.keyCost))
                .append(Component.literal("§7)"))
            lines += line to -haul.keyCost
        }
        val profit = haul.profit

        val message = Component.literal("§eProfit for $corpse Corpse§e: ").append(ItemTracker.coinsComponent(profit))
        val hover = Component.empty()
        lines.sortedByDescending { it.second }.forEachIndexed { index, (line, _) ->
            if (index > 0) hover.append("\n")
            hover.append(line)
        }
        hover.append("\n\n").append(message.copy())
        ChatUtils.chat(message.withStyle { it.withHoverEvent(HoverEvent.ShowText(hover)) })
        // Right below the profit: the key was not spent, so it is not in the cost
        if (haul.keySaved) ChatUtils.chat(Component.literal("§aYour key was saved by the Resourceful perk!"))
    }

    /**
     * Where the display is shown. A Vanguard shaft has "FAIR1" in the scoreboard's server line (SkyHanni's
     * mineshaft detection).
     */
    private fun isEnabled(): Boolean {
        if (!config.enabled || !SkyBlockUtils.inSkyBlock) return false
        val island = SkyBlockUtils.currentIsland
        return when (config.showIn) {
            VanguardCorpseTrackerConfig.ShowIn.MINESHAFTS_AND_TUNNELS ->
                island == GLACITE_MINESHAFT || (island == DWARVEN_MINES && SkyBlockUtils.currentArea in GLACITE_AREAS)
            else -> island == GLACITE_MINESHAFT && ScoreboardData.cleanLines.any { vanguardShaftPattern.containsMatchIn(it) }
        }
    }

    private val vanguardShaftPattern = Regex("\\bFAIR_?1\\b")
    private const val DWARVEN_MINES = "mining_3"
    private val GLACITE_AREAS = setOf("Glacite Tunnels", "Great Glacite Lake", "Dwarven Base Camp", "Fossil Research Center")

    @HandleEvent
    fun onRender(event: GuiRenderEvent) {
        // Under a menu it is drawn by the menu events below, only with Show In Menus
        if (com.kai.utils.compat.McCompat.currentScreen() !is net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<*>) render(event.context)
    }

    @HandleEvent
    fun onInventoryRender(event: InventoryRenderEvent) {
        if (config.inMenus) render(event.context)
    }

    @HandleEvent
    fun onContainerRender(event: com.kai.events.render.ContainerRenderEvent) {
        if (config.inMenus) render(event.context)
    }

    private fun render(context: GuiGraphicsExtractor) {
        if (!isEnabled()) return
        config.position.renderLines(context, buildDisplay(), "Vanguard Corpse Tracker", title = "§lVanguard Corpse Tracker")
    }

    /**
     * Same layout as the slayer trackers: Priority stats (big), the loot with the Skeleton Keys at the bottom,
     * then the Secondary stats.
     */
    private fun buildDisplay(): List<OverlayLine> {
        val total = tracker.total ?: return listOf(OverlayLine("§7Waiting for the profile to load..."))

        fun statLine(stat: VanguardStat, scale: Float = 1f): OverlayLine? {
            val (name, value) = when (stat) {
                VanguardStat.TOTAL_PROFIT -> total.totalProfitLabel to ItemTracker.formatProfit(profit(total))
                VanguardStat.SESSION_PROFIT -> "Session Profit" to ItemTracker.formatProfit(profit(tracker.session))
                VanguardStat.VANGUARDS_OPENED -> "Vanguards Opened" to "§e${total.vanguardsOpened.addSeparators()}"
                VanguardStat.DIVIDER -> return null
            }
            return OverlayLine("§7$name", cells = listOf(OverlayCell(value, scale)))
        }

        val stats = config.stats
        val dividerIndex = stats.indexOf(VanguardStat.DIVIDER).takeIf { it >= 0 } ?: stats.size
        val priorityStats = stats.take(dividerIndex)
        val secondaryStats = stats.drop(dividerIndex + 1)

        val areas = mutableListOf<List<OverlayLine>>()
        if (priorityStats.isNotEmpty()) areas += priorityStats.mapNotNull { statLine(it, PRIORITY_SCALE) }

        val items = tracker.dropLines(total, ItemPriceApi.source, "Coins").take(config.shownItems)
            .map { ItemTracker.formatDropLine(it, showValue = true) }
        // Always the last line of the loot area: the keys spent
        val keys = OverlayLine(
            " Skeleton Keys",
            icon = ItemIcons.get(keyId),
            reserveIconSpace = true,
            cells = listOf(
                OverlayCell("§7${total.keysUsed.addSeparators()}"),
                OverlayCell(ItemTracker.formatCoins(-keyCost(total))),
            ),
        )
        // Below the keys, once something was paid for warps
        val warps = OverlayLine(
            " Paid for Warps",
            reserveIconSpace = true,
            cells = listOf(
                OverlayCell("§7${total.warpsPaid.addSeparators()}"),
                OverlayCell(ItemTracker.formatCoins(-total.paidForWarps)),
            ),
        ).takeIf { total.paidForWarps > 0 }
        areas += items + keys + listOfNotNull(warps)

        if (secondaryStats.isNotEmpty()) areas += secondaryStats.mapNotNull { statLine(it) }
        return areas.flatMapIndexed { index, area -> if (index == 0) area else listOf(OverlayLine.spacer()) + area }
    }

    private fun keyCost(data: Data): Double = (ItemPriceApi.getPrice(keyId) ?: 0.0) * data.keysUsed

    private fun profit(data: Data): Double =
        tracker.itemProfit(data, ItemPriceApi.source) - keyCost(data) - data.paidForWarps

    private var resetTotalRequested = SimpleTimeMark.farPast()

    fun resetSession() {
        tracker.session.reset()
        ChatUtils.chat("Vanguard Corpse Tracker session reset.")
    }

    fun resetTotal() {
        val total = tracker.total ?: return ChatUtils.error("The profile is not loaded yet.")
        if (resetTotalRequested.passedSince() > 5.seconds) {
            resetTotalRequested = SimpleTimeMark.now()
            ChatUtils.chat("§eClick Reset again within 5 seconds to clear the total Vanguard Corpse profit of this profile.")
            return
        }
        resetTotalRequested = SimpleTimeMark.farPast()
        total.reset()
        ConfigManager.saveStorage()
        ChatUtils.chat("Vanguard Corpse Tracker total reset.")
    }

    private const val PRIORITY_SCALE = 1.5f
}
