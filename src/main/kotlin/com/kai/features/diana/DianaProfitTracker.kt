package com.kai.features.diana

import com.kai.utils.tracker.TrackerEditScreen
import com.google.gson.annotations.Expose
import com.google.gson.annotations.SerializedName
import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.data.ProfileStorageData
import com.kai.data.repo.RepoManager
import com.kai.events.RepositoryReloadEvent
import com.kai.events.chat.ChatMessageEvent
import com.kai.events.minecraft.SecondPassedEvent
import com.kai.events.render.GuiRenderEvent
import com.kai.events.render.InventoryRenderEvent
import com.kai.events.skyblock.ItemAddEvent
import com.kai.module.KaiModule
import com.kai.utils.ItemUtils.getInternalName
import com.kai.utils.RegexUtils.matchMatcher
import com.kai.utils.RegexUtils.matches
import com.kai.utils.SimpleTimeMark
import com.kai.utils.SkyBlockUtils
import com.kai.utils.StringUtils.addSeparators
import com.kai.utils.repopatterns.RepoPattern
import com.kai.utils.tracker.ItemTrackerData
import com.kai.utils.tracker.SimpleProfitTracker
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import kotlin.time.Duration.Companion.seconds

/**
 * Like SkyHanni's Diana Profit Tracker: what Griffin burrows give (constants/DianaDrops.json items and the dug out
 * coins) and how many were dug. Besides the total and the session, everything is also kept for the current mayor
 * term (one SkyBlock year from the election), which is what /pc !profit diana tells.
 * Counted while in the Hub with a spade in the hotbar; time only while digging.
 */
@KaiModule
object DianaProfitTracker {
    private val config get() = Kai.config.diana.profitTracker

    class Data : ItemTrackerData() {
        @Expose var burrowsDug: Long = 0

        override fun reset() {
            super.reset()
            burrowsDug = 0
        }
    }

    val profit = SimpleProfitTracker("Diana Profit Tracker", { ProfileStorageData.profileSpecific?.dianaProfitTracker }, ::Data, ::mayorData)
    private val tracker get() = profit.tracker

    /** The data of the current mayor term; a new term starts empty. */
    fun mayorData(): Data? {
        val storage = ProfileStorageData.profileSpecific ?: return null
        val year = currentMayorYear()
        if (storage.dianaMayorYear != year) {
            // The event that just ended is saved before its data is cleared
            if (storage.dianaMayorYear != 0) {
                DianaPastEvents.archive(storage, storage.dianaMayorYear, storage.dianaMayorTracker, profit.profit(storage.dianaMayorTracker))
            }
            storage.dianaMayorYear = year
            storage.dianaMayorTracker.reset()
            storage.dianaMayorMobs.clear()
            storage.dianaEventDrops.clear()
        }
        return storage.dianaMayorTracker
    }

    class DropsJson {
        @Expose @SerializedName("diana_drops") val dianaDrops: Set<String> = emptySet()
    }

    private var allowedDrops = setOf<String>()

    /** Opens the item editor for the data the overlay shows (the current mayor term). */
    fun openEditor() = TrackerEditScreen.open(
        "Diana Profit Tracker",
        TrackerEditScreen.Page("Diana", { allowedDrops }, { mayorData() }),
    )

    init {
        load()
    }

    private fun load() {
        RepoManager.getConstant<DropsJson>("DianaDrops")?.let { allowedDrops = it.dianaDrops }
    }

    @HandleEvent
    fun onRepoReload(event: RepositoryReloadEvent) = load()

    /**
     * REGEX-TEST: You dug out a Griffin Burrow!
     * REGEX-TEST: You finished the Griffin burrow chain! (4/4)
     */
    private val dugOutPattern by RepoPattern.pattern(
        "diana.tracker.burrow",
        "(?:You dug out a Griffin Burrow!|You finished the Griffin burrow chain!).*",
    )

    // REGEX-TEST: Wow! You dug out 1,000 coins!
    private val coinsPattern by RepoPattern.pattern("diana.tracker.coins", "Wow! You dug out (?<coins>[\\d,.]+) coins!")

    /**
     * REGEX-TEST: RARE DROP! You dug out a Griffin Feather!
     * REGEX-TEST: Follow the arrows to find the treasure!
     */
    private val activityPattern by RepoPattern.pattern(
        "diana.tracker.activity",
        "RARE DROP! You dug out a Griffin Feather!|Follow the arrows to find the treasure!|.*You dug out a .*!",
    )

    private var lastActivity = SimpleTimeMark.farPast()

    /** In the Hub with a Diana spade in the hotbar. */
    fun isDoingDiana(): Boolean {
        if (!SkyBlockUtils.inSkyBlock || SkyBlockUtils.currentIsland != HUB) return false
        val inventory = Minecraft.getInstance().player?.inventory ?: return false
        return (0 until 9).any { inventory.getItem(it).getInternalName() in SPADES }
    }

    @HandleEvent
    fun onChat(event: ChatMessageEvent) {
        if (!config.enabled || !isDoingDiana()) return
        val message = event.cleanMessage
        if (dugOutPattern.matches(message)) {
            lastActivity = SimpleTimeMark.now()
            tracker.modify { it.burrowsDug++ }
            return
        }
        coinsPattern.matchMatcher(message) {
            lastActivity = SimpleTimeMark.now()
            group("coins").replace(",", "").toDoubleOrNull()?.let { tracker.addCoins(it.toLong()) }
            return
        }
        if (activityPattern.matches(message)) lastActivity = SimpleTimeMark.now()
    }

    @HandleEvent
    fun onItemAdd(event: ItemAddEvent) {
        if (!config.enabled || !isDoingDiana()) return
        if (event.id !in allowedDrops) return
        lastActivity = SimpleTimeMark.now()
        tracker.addItem(event.id, event.name, event.amount)
    }

    @HandleEvent
    fun onSecondPassed(event: SecondPassedEvent) {
        if (config.enabled && isDoingDiana() && lastActivity.passedSince() < ACTIVE_TIME) tracker.addUptime(1)
    }

    /** "Diana profit: 1.12b (1d 12h 56m at 56.7m/h)" for the current mayor. */
    fun partySummary(): String {
        val data = mayorData() ?: return "Diana profit: not loaded yet"
        return profit.partyLine("Diana profit", data)
    }

    /** "1,234 burrows at 120/h" (total of this mayor, over the time played). */
    fun burrowsSummary(): String {
        val data = mayorData() ?: return "Burrows: not loaded yet"
        val perHour = if (data.uptimeSeconds > 0) data.burrowsDug * 3600 / data.uptimeSeconds else 0L
        return "${data.burrowsDug.addSeparators()} burrows at ${perHour.addSeparators()}/h"
    }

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
        if (!config.enabled || !isDoingDiana()) return
        // The total is this event: everything since the current mayor was elected
        val lines = profit.display(
            config.shownItems,
            "Dug Out Coins",
            stats = { data -> listOf(SimpleProfitTracker.Stat("Burrows", "§e${data.burrowsDug.addSeparators()}")) },
            totalData = mayorData(),
            order = config.stats,
            // Always shown, whatever the Stats list says
            always = { data ->
                listOf(SimpleProfitTracker.Stat("Burrows / h", "§e${(if (data.uptimeSeconds > 0) data.burrowsDug * 3600 / data.uptimeSeconds else 0L).addSeparators()}"))
            },
        )
        config.position.renderLines(context, lines, "Diana Profit Tracker", title = "§lDiana Profit Tracker")
    }

    /** The SkyBlock year whose election chose the current mayor: elections end on Late Spring 27th. */
    private fun currentMayorYear(): Int {
        val elapsed = System.currentTimeMillis() - SKYBLOCK_EPOCH
        return ((elapsed - ELECTION_END_OFFSET) / YEAR_MILLIS + 1).toInt()
    }

    private const val HUB = "hub"
    private val SPADES = setOf("ANCESTRAL_SPADE", "ARCHAIC_SPADE", "DEIFIC_SPADE")
    private val ACTIVE_TIME = 60.seconds

    private const val SKYBLOCK_EPOCH = 1559829300000L
    private const val YEAR_MILLIS = 124 * 60 * 60 * 1000L
    private const val DAY_MILLIS = YEAR_MILLIS / 12 / 31

    /** Late Spring (third month) 27th: two months and 26 days into the year. */
    private const val ELECTION_END_OFFSET = (2 * 31 + 26) * DAY_MILLIS
}
