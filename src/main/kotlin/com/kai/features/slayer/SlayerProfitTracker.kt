package com.kai.features.slayer

import com.kai.utils.tracker.TrackerEditScreen
import com.google.gson.annotations.Expose
import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.config.ConfigManager
import com.kai.data.ItemPriceApi
import com.kai.data.ProfileStorageData
import com.kai.data.SlayerApi
import com.kai.data.SlayerType
import com.kai.data.repo.RepoManager
import com.kai.events.RepositoryReloadEvent
import com.kai.events.chat.ChatMessageEvent
import com.kai.events.minecraft.SecondPassedEvent
import com.kai.events.render.GuiRenderEvent
import com.kai.events.render.InventoryRenderEvent
import com.kai.events.skyblock.ItemAddEvent
import com.kai.events.skyblock.PurseChangeCause
import com.kai.events.skyblock.PurseChangeEvent
import com.kai.events.skyblock.SlayerQuestCompleteEvent
import com.kai.module.KaiModule
import com.kai.test.command.ErrorManager
import com.kai.ui.ItemIcons
import com.kai.ui.OverlayCell
import com.kai.ui.OverlayLine
import com.kai.utils.ChatUtils
import com.kai.utils.RegexUtils.matchMatcher
import com.kai.utils.SimpleTimeMark
import com.kai.utils.StringUtils.addSeparators
import com.kai.utils.StringUtils.removeColor
import com.kai.utils.TimeUtils
import com.kai.utils.repopatterns.RepoPattern
import com.kai.utils.tracker.ItemTracker
import com.kai.utils.tracker.ItemTrackerData
import net.minecraft.client.gui.GuiGraphicsExtractor
import kotlin.time.Duration.Companion.seconds

/**
 * Profit tracker for every slayer, working like SkyHanni's Slayer Profit Tracker.
 *
 * While a slayer quest is active in that slayer's area it tracks:
 * - the boss drops of that slayer, tiers I to V (from [DropsJson]), valued with bazaar / lowest BIN prices
 * - coins from killing mobs, and the coins paid to start quests
 * - bosses killed, and the time spent slaying (AFK time is not counted)
 *
 * Each slayer tier has its own tracker ("Tarantula Broodfather IV", "Voidgloom Seraph III"...). The display is
 * only shown with an active quest in the right area. The total is saved per profile and survives restarts;
 * the session starts empty every time the game starts.
 */
@KaiModule
object SlayerProfitTracker {
    private val config get() = Kai.config.slayer.profitTracker

    // REGEX-TEST: Took 1.9k coins from your bank for auto-slayer...
    private val autoSlayerBankPattern by RepoPattern.pattern(
        "slayer.autoslayer.bank",
        "Took (?<coins>.+) coins from your bank for auto-slayer\\.\\.\\.",
    )

    // REGEX-TEST: RARE DROP! Hamster Wheel (+25% ✯ Magic Find)
    // REGEX-TEST: VERY RARE DROP! Packmaster Shard
    private val bossDropChatPattern by RepoPattern.pattern(
        "slayer.chat.bossdrop",
        "(?:[A-Z]+ )*DROP! (?<item>.+?)(?: \\(\\+.*)?",
    )

    private const val DROPS_FILE = "SlayerProfitTrackerItems"

    /**
     * constants/SlayerProfitTrackerItems.json: the boss drops of every slayer per tier, from the wiki.
     * The copy bundled in the mod is used unless the repository has its own.
     */
    class DropsJson {
        class Drop {
            @Expose val id: String = ""
            @Expose val name: String = ""
            @Expose val amount: String = ""
            @Expose val chance: String = ""
        }

        class Slayer {
            @Expose val source: String = ""

            /** Tier number ("1" to "5") -> drops of that tier. */
            @Expose val tiers: Map<String, List<Drop>> = emptyMap()

            fun allIds(): Set<String> = tiers.values.flatten().map { it.id }.filter { it.isNotEmpty() }.toSet()
        }

        /** Slayer name as in [SlayerType.displayName] -> its drops. */
        @Expose val slayers: Map<String, Slayer> = emptyMap()
    }

    class Data : ItemTrackerData() {
        /** Coins paid to start slayer quests, saved as a negative number. */
        @Expose
        var spawnCosts: Long = 0

        @Expose
        var bossesKilled: Long = 0

        override fun reset() {
            super.reset()
            spawnCosts = 0
            bossesKilled = 0
        }

        /** Adds everything from [other] into this data, used to join the old per-tier trackers. */
        fun addAll(other: Data) {
            for ((id, item) in other.items) {
                val target = items.getOrPut(id) { TrackedItem() }
                target.amount += item.amount
                target.timesGained += item.timesGained
                if (target.name.isEmpty()) target.name = item.name
            }
            coins += other.coins
            uptimeSeconds += other.uptimeSeconds
            spawnCosts += other.spawnCosts
            bossesKilled += other.bossesKilled
        }
    }

    /** The boss drops that get the rare drop animation (dyes have their own, see DyeDropAnimation), with its color. */
    /** [big]: the full reveal; the others get the mini one. */
    enum class RareDrop(val id: String, val displayName: String, val color: Int, val big: Boolean = false) {
        SEVERED_HAND("SEVERED_HAND", "§6§lSevered Hand", 0x8BC34A),
        SCYTHE_BLADE("SCYTHE_BLADE", "§6§lScythe Blade", 0x5FE8FF),
        DIGESTED_MOSQUITO("DIGESTED_MOSQUITO", "§6§lDigested Mosquito", 0xD04848),
        SHREDDED_SINEW("SHARD_OF_THE_SHREDDED", "§6§lShredded Sinew", 0xE04848),
        OVERFLUX_CAPACITOR("OVERFLUX_CAPACITOR", "§5§lOverflux Capacitor", 0x55AAFF),
        WARDEN_HEART("WARDEN_HEART", "§6§lWarden Heart", 0x3FD9C8, big = true),
        JUDGEMENT_CORE("JUDGEMENT_CORE", "§6§lJudgement Core", 0xC63FF0, big = true),
        PRIMORDIAL_EYE("PRIMORDIAL_EYE", "§6§lPrimordial Eye", 0xB040FF, big = true),
        ARCHFIEND_DICE("HIGH_CLASS_ARCHFIEND_DICE", "§6§lHigh Class Archfiend Dice", 0xFF5533, big = true),
        ;

        override fun toString() = displayName.replace(Regex("§."), "")
    }

    private val rareById = RareDrop.entries.associateBy { it.id }

    /** Plays the rare drop animation of [drop], also to try it out (Debug). */
    fun playRareDrop(drop: RareDrop) =
        com.kai.ui.anim.DropReveal.show(com.kai.ui.anim.DropReveal.Drop(drop.id, drop.displayName, drop.color, null, drop.big))

    /** Slayer -> ids of every boss drop of every tier. (After the two above: loading uses them.) */
    private var allowedDrops: Map<SlayerType, Set<String>> = loadDrops()

    private fun loadDrops(): Map<SlayerType, Set<String>> {
        val json = RepoManager.getConstant<DropsJson>(DROPS_FILE)
        val drops = SlayerType.entries.associateWith { type -> json?.slayers?.get(type.displayName)?.allIds().orEmpty() }
        val missing = drops.filterValues { it.isEmpty() }.keys
        if (missing.isNotEmpty()) {
            ErrorManager.logErrorWithData("No drops found in $DROPS_FILE.json for ${missing.joinToString { it.displayName }}")
        }
        Kai.logger.info("Loaded slayer drops: ${drops.entries.joinToString { "${it.key.displayName} ${it.value.size}" }}")
        return drops
    }

    /** Boss drops the slayer quest gave that the list does not know yet (new items Hypixel adds), see [learnDrop]. */
    private fun allowed(type: SlayerType): Set<String> =
        allowedDrops[type].orEmpty() + ProfileStorageData.profileSpecific?.learnedSlayerDrops?.get(type.displayName).orEmpty()

    /** The last "RARE DROP! <item>" line of the chat: the name and when it came. */
    private var lastDropMessage: Pair<String, SimpleTimeMark>? = null

    /**
     * New boss drops add themselves: the chat announces a drop ("RARE DROP! Packmaster Shard") and a moment later the
     * item arrives, so an item with that name the list does not know is a drop of this slayer, and from then on it is
     * tracked (saved per profile). Only while the right slayer is being done in its own area.
     */
    private fun learnDrop(type: SlayerType, event: ItemAddEvent): Boolean {
        val (name, time) = lastDropMessage ?: return false
        if (time.passedSince() > LEARN_WINDOW || event.name.removeColor().trim() != name) return false
        val storage = ProfileStorageData.profileSpecific ?: return false
        storage.learnedSlayerDrops.getOrPut(type.displayName) { mutableSetOf() }.add(event.id)
        ConfigManager.saveStorage()
        Kai.logger.info("Learned a new ${type.displayName} drop: ${event.id}")
        return true
    }

    /** One tracker per slayer (all tiers together), keyed by the slayer name like "Tarantula Broodfather". */
    private val trackers = mutableMapOf<SlayerType, ItemTracker<Data>>()

    /** The tracker of the active quest's slayer, or null without a slayer quest. */
    private fun getTracker(): ItemTracker<Data>? {
        val type = SlayerApi.activeType ?: return null
        return trackers.getOrPut(type) {
            ItemTracker(totalData = { totalData(type) }, createData = ::Data)
        }
    }

    private fun totalData(type: SlayerType): Data? {
        val storage = ProfileStorageData.profileSpecific ?: return null
        val data = storage.slayerProfitTrackers.getOrPut(type.displayName) { Data() }
        joinOldTrackers(storage.slayerProfitTrackers, type, data)
        joinOldTrackers(storage.tarantulaProfitTrackers, type, data)
        return data
    }

    /**
     * Older versions saved one tracker per tier ("Tarantula Broodfather IV"). Those are added into the slayer's
     * single tracker once and then removed.
     */
    private fun joinOldTrackers(trackers: MutableMap<String, Data>, type: SlayerType, into: Data) {
        val oldKeys = trackers.keys.filter { it != type.displayName && SlayerType.getByName(it) == type }
        for (key in oldKeys) {
            trackers.remove(key)?.let(into::addAll)
        }
        if (oldKeys.isNotEmpty()) ConfigManager.saveStorage()
    }

    private var resetTotalRequested = SimpleTimeMark.farPast()

    /** Opens the item editor with a page per slayer, starting at the active one. */
    fun openEditor() {
        val pages = SlayerType.entries.map { type ->
            TrackerEditScreen.Page(type.displayName, { allowed(type) }, { totalData(type) })
        }
        TrackerEditScreen.open("Slayer Trackers", pages, SlayerType.entries.indexOf(SlayerApi.activeType).coerceAtLeast(0))
    }

    /**
     * Like SkyHanni: a slayer quest is active and the player is in that slayer's area. Only then the display is
     * shown and drops, coins and time are counted.
     */
    private fun typeEnabled() = SlayerApi.activeType?.let(config::isEnabled) == true

    private fun isEnabled() = typeEnabled() && SlayerApi.isInCorrectArea

    @HandleEvent
    fun onRepoReload(event: RepositoryReloadEvent) {
        allowedDrops = loadDrops()
    }

    @HandleEvent
    fun onItemAdd(event: ItemAddEvent) {
        if (!isEnabled()) return
        val type = SlayerApi.activeType ?: return
        if (event.id !in allowed(type) && !learnDrop(type, event)) return
        getTracker()?.addItem(event.id, event.name, event.amount)
        showRareDrop(event.id)
    }

    /** The best boss drops are revealed in the middle of the screen, like the Diana ones. */
    private fun showRareDrop(id: String) {
        playRareDrop(rareById[id] ?: return)
    }

    @HandleEvent
    fun onPurseChange(event: PurseChangeEvent) {
        if (!typeEnabled()) return
        val tracker = getTracker() ?: return
        when (event.cause) {
            PurseChangeCause.GAIN_MOB_KILL -> {
                if (!SlayerApi.isInCorrectArea || event.coins >= MAX_MOB_COINS) return
                tracker.addCoins(event.coins.toLong())
            }
            PurseChangeCause.LOSE_SLAYER_QUEST_STARTED -> {
                if (event.coins < MAX_SPAWN_COST || event.coins > 0) return
                tracker.modify { it.spawnCosts += event.coins.toLong() }
            }
            else -> Unit
        }
    }

    @HandleEvent
    fun onChat(event: ChatMessageEvent) {
        if (!typeEnabled()) return
        bossDropChatPattern.matchMatcher(event.cleanMessage) {
            lastDropMessage = group("item").trim() to SimpleTimeMark.now()
        }
        autoSlayerBankPattern.matchMatcher(event.cleanMessage) {
            val coins = parseShortNumber(group("coins")) ?: return@matchMatcher
            getTracker()?.modify { it.spawnCosts -= coins.toLong() }
        }
    }

    @HandleEvent
    fun onQuestComplete(event: SlayerQuestCompleteEvent) {
        if (!typeEnabled()) return
        getTracker()?.modify { it.bossesKilled++ }
    }

    @HandleEvent
    fun onSecondPassed(event: SecondPassedEvent) {
        // Count time only while slaying and not AFK
        if (isEnabled() && SlayerApi.lastActivity.passedSince() < AFK_TIMEOUT) getTracker()?.addUptime(1)
    }

    @HandleEvent
    fun onRender(event: GuiRenderEvent) {
        // Under a menu it is drawn by the menu events below, only with Show In Menus
        if (com.kai.utils.compat.McCompat.currentScreen() !is net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<*>) render(event.context)
    }

    /** With Show In Menus, the tracker is also shown in your inventory and in menus. */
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
        val type = SlayerApi.activeType ?: return
        val tracker = getTracker() ?: return
        val title = "§l${type.shortName} Slayer Tracker"
        config.position.renderLines(context, buildDisplay(tracker), "Slayer Profit Tracker", title = title)
    }

    /**
     * Three areas, separated by short gaps, with every value aligned in columns on the right:
     * 1. Priority stats (above the divider in Stats), with big numbers
     * 2. Drops: every drop and the Scavenger Coins sorted by value, then the Spawn Costs at the bottom
     * 3. Secondary stats (below the divider in Stats), normal size
     */
    private fun buildDisplay(tracker: ItemTracker<Data>): List<OverlayLine> {
        val total = tracker.total ?: return listOf(OverlayLine("§7Waiting for the profile to load..."))

        val totalProfit = profit(tracker, total)
        val totalHours = total.uptimeSeconds / 3600.0
        // The timers only count while slaying; after a while without activity they stop and show a pause sign
        val paused = SlayerApi.lastActivity.passedSince() >= AFK_TIMEOUT
        val pauseSign = if (paused) "§7⏸ " else ""

        fun statLine(stat: SlayerStat, scale: Float = 1f): OverlayLine? {
            val (name, value) = when (stat) {
                SlayerStat.TOTAL_PROFIT -> total.totalProfitLabel to ItemTracker.formatProfit(totalProfit)
                SlayerStat.SESSION_PROFIT -> "Session Profit" to ItemTracker.formatProfit(profit(tracker, tracker.session))
                // Total profit divided by the total time
                SlayerStat.PROFIT_PER_HOUR ->
                    "Profit/Hour" to ItemTracker.formatProfit(if (totalHours > 0) totalProfit / totalHours else 0.0) + "/h"
                SlayerStat.TOTAL_BOSSES_KILLED -> "Total Bosses Killed" to "§e${total.bossesKilled.addSeparators()}"
                SlayerStat.SESSION_BOSSES_KILLED -> "Session Bosses Killed" to "§e${tracker.session.bossesKilled.addSeparators()}"
                SlayerStat.TOTAL_TIME -> "Total Time" to "$pauseSign§e${TimeUtils.formatSeconds(total.uptimeSeconds)}"
                SlayerStat.SESSION_TIME -> "Session Time" to "$pauseSign§e${TimeUtils.formatSeconds(tracker.session.uptimeSeconds)}"
                SlayerStat.DIVIDER -> return null
            }
            return OverlayLine("§7$name", cells = listOf(OverlayCell(value, scale)))
        }

        val stats = config.stats
        val dividerIndex = stats.indexOf(SlayerStat.DIVIDER).takeIf { it >= 0 } ?: stats.size
        val priorityStats = stats.take(dividerIndex)
        val secondaryStats = stats.drop(dividerIndex + 1)

        val areas = mutableListOf<List<OverlayLine>>()
        if (priorityStats.isNotEmpty()) areas += priorityStats.mapNotNull { statLine(it, PRIORITY_SCALE) }

        val drops = tracker.dropLines(total, ItemPriceApi.source, SCAVENGER_COINS).take(config.shownItems)
            .map { ItemTracker.formatDropLine(it, showValue = true) }
        // Always the last line of the drops area
        val spawnCosts = OverlayLine(
            " Spawn Costs",
            icon = ItemIcons.get(SPAWN_COSTS_ICON),
            reserveIconSpace = true,
            cells = listOf(OverlayCell(ItemTracker.formatCoins(total.spawnCosts.toDouble()))),
        )
        areas += drops + spawnCosts

        if (secondaryStats.isNotEmpty()) areas += secondaryStats.mapNotNull { statLine(it) }

        return areas.flatMapIndexed { index, area -> if (index == 0) area else listOf(OverlayLine.spacer()) + area }
    }

    /** Size of the numbers of the Priority stats. */
    private const val PRIORITY_SCALE = 1.5f

    private const val SCAVENGER_COINS = "Scavenger Coins"

    /** Cracked Piggy Bank from the wiki, for the coins spent on quests. */
    private const val SPAWN_COSTS_ICON = "CRACKED_PIGGY_BANK"

    private fun profit(tracker: ItemTracker<Data>, data: Data): Double =
        tracker.itemProfit(data, ItemPriceApi.source) + data.spawnCosts

    /** The reset buttons act on the tracker of the active quest's slayer. */
    private fun trackerForReset(): ItemTracker<Data>? = getTracker() ?: run {
        ChatUtils.error("No active slayer quest. Start a quest of the slayer you want to reset first.")
        null
    }

    fun resetSession() {
        val tracker = trackerForReset() ?: return
        tracker.session.reset()
        ChatUtils.chat("${SlayerApi.activeType?.displayName} Profit Tracker session reset.")
    }

    fun resetTotal() {
        val tracker = trackerForReset() ?: return
        val total = tracker.total ?: return ChatUtils.error("The profile is not loaded yet.")
        if (resetTotalRequested.passedSince() > 5.seconds) {
            resetTotalRequested = SimpleTimeMark.now()
            ChatUtils.chat("§eClick Reset again within 5 seconds to clear the total ${SlayerApi.activeType?.displayName} profit of this profile.")
            return
        }
        resetTotalRequested = SimpleTimeMark.farPast()
        total.reset()
        ConfigManager.saveStorage()
        ChatUtils.chat("${SlayerApi.activeType?.displayName} Profit Tracker total reset.")
    }

    /** "1.9k" -> 1900.0 */
    private fun parseShortNumber(text: String): Double? {
        val clean = text.replace(",", "").trim().lowercase()
        val multiplier = when (clean.lastOrNull()) {
            'k' -> 1_000.0
            'm' -> 1_000_000.0
            else -> 1.0
        }
        return (if (multiplier == 1.0) clean else clean.dropLast(1)).toDoubleOrNull()?.times(multiplier)
    }

    private val LEARN_WINDOW = 15.seconds
    private const val MAX_MOB_COINS = 100_000.0
    private const val MAX_SPAWN_COST = -350_000.0
    private val AFK_TIMEOUT = 60.seconds
}

