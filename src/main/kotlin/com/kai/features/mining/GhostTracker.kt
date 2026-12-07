package com.kai.features.mining

import com.kai.utils.tracker.TrackerEditScreen
import com.google.gson.annotations.Expose
import com.google.gson.annotations.SerializedName
import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.data.ProfileStorageData
import com.kai.data.TabListData
import com.kai.data.repo.RepoManager
import com.kai.events.RepositoryReloadEvent
import com.kai.events.chat.ChatMessageEvent
import com.kai.events.minecraft.SecondPassedEvent
import com.kai.events.minecraft.WorldChangeEvent
import com.kai.events.render.GuiRenderEvent
import com.kai.events.render.InventoryRenderEvent
import com.kai.events.skyblock.ItemAddEvent
import com.kai.events.skyblock.PurseChangeCause
import com.kai.events.skyblock.PurseChangeEvent
import com.kai.module.KaiModule
import com.kai.utils.RegexUtils.matchMatcher
import com.kai.utils.RegexUtils.matches
import com.kai.utils.SimpleTimeMark
import com.kai.utils.SkyBlockUtils
import com.kai.utils.StringUtils.addSeparators
import com.kai.utils.StringUtils.parseNumber
import com.kai.utils.repopatterns.RepoPattern
import com.kai.utils.tracker.ItemTrackerData
import com.kai.utils.tracker.SimpleProfitTracker
import net.minecraft.client.gui.GuiGraphicsExtractor
import kotlin.time.Duration.Companion.seconds

/**
 * Like SkyHanni's Ghost Tracker: drops, coins and kills of ghosts in The Mist (Dwarven Mines).
 * - Drops: "RARE DROP! Sorrow (+210 ✯ Magic Find)" for the items in constants/GhostDrops.json, and the gemstones
 *   in its sack list going into the sacks.
 * - Coins: from each kill, and 1M from a Bag of Cash.
 * - Kills: from the Ghost line of the Bestiary tab list widget (" Ghost 21: 29,614/40,000").
 */
@KaiModule
object GhostTracker {
    private val config get() = Kai.config.mining.ghostTracker

    class Data : ItemTrackerData() {
        @Expose var kills: Long = 0
        @Expose var sinceSorrow: Long = 0

        override fun reset() {
            super.reset()
            kills = 0
            sinceSorrow = 0
        }
    }

    val profit = SimpleProfitTracker("Ghost Tracker", { ProfileStorageData.profileSpecific?.ghostTracker }, ::Data)
    private val tracker get() = profit.tracker

    class DropsJson {
        @Expose @SerializedName("ghost_drops") val ghostDrops: Set<String> = emptySet()
        @Expose @SerializedName("sacks_drops") val sacksDrops: Set<String> = emptySet()
    }

    private var drops = DropsJson()

    /** Opens the item editor. */
    fun openEditor() = TrackerEditScreen.open(
        "Ghost Tracker",
        TrackerEditScreen.Page("Ghosts", { drops.ghostDrops + drops.sacksDrops }, { tracker.total }),
    )

    init {
        loadDrops()
    }

    private fun loadDrops() {
        RepoManager.getConstant<DropsJson>("GhostDrops")?.let { drops = it }
    }

    @HandleEvent
    fun onRepoReload(event: RepositoryReloadEvent) = loadDrops()

    /**
     * REGEX-TEST: RARE DROP! Sorrow (+210% ✯ Magic Find)
     * REGEX-TEST: RARE DROP! Plasma (+183 ✯ Magic Find)
     */
    private val dropPattern by RepoPattern.pattern(
        "mining.ghost.drop",
        "RARE DROP! (?<item>.+?) \\(\\+[\\d,]+%? ?.? ?Magic Find\\)",
    )

    // REGEX-TEST: The ghost's death materialized 1,000,000 coins from the mists!
    private val bagOfCashPattern by RepoPattern.pattern(
        "mining.ghost.bagofcash",
        "The ghost's death materialized 1,000,000 coins from the mists!",
    )

    /**
     * REGEX-TEST:  Ghost 21: 29,614/40,000
     * REGEX-TEST:  Ghost 25: MAX
     */
    private val bestiaryPattern by RepoPattern.pattern(
        "mining.ghost.bestiary",
        "\\s*Ghost (?:\\d+|[XVI]+): (?<kills>[\\d,.]+)/.*",
    )

    private val nameIds = mapOf("Sorrow" to "SORROW", "Plasma" to "PLASMA", "Volta" to "VOLTA", "Ghostly Boots" to "GHOST_BOOTS")

    private var lastBestiaryKills: Long? = null
    private var lastKill = SimpleTimeMark.farPast()

    private fun inArea() = SkyBlockUtils.inSkyBlock && SkyBlockUtils.currentIsland == DWARVEN_MINES &&
        SkyBlockUtils.currentArea == "The Mist"

    private fun isActive() = config.enabled && inArea()

    @HandleEvent
    fun onChat(event: ChatMessageEvent) {
        if (!isActive()) return
        val message = event.cleanMessage
        dropPattern.matchMatcher(message) {
            val name = group("item").trim()
            val id = nameIds[name] ?: return@matchMatcher
            if (id !in drops.ghostDrops) return@matchMatcher
            tracker.addItem(id, "§f$name", 1)
            if (id == "SORROW") tracker.modify { it.sinceSorrow = 0 }
        }
        if (bagOfCashPattern.matches(message)) tracker.addCoins(1_000_000)
    }

    @HandleEvent
    fun onItemAdd(event: ItemAddEvent) {
        if (!isActive() || event.source != ItemAddEvent.Source.SACKS || event.id !in drops.sacksDrops) return
        tracker.addItem(event.id, event.name, event.amount)
    }

    @HandleEvent
    fun onPurseChange(event: PurseChangeEvent) {
        if (!isActive() || event.cause != PurseChangeCause.GAIN_MOB_KILL) return
        if (event.coins !in 200.0..15_000.0) return
        tracker.addCoins(event.coins.toLong())
    }

    @HandleEvent
    fun onSecondPassed(event: SecondPassedEvent) {
        if (!isActive()) return
        readBestiary()
        if (lastKill.passedSince() < AFK_TIMEOUT) tracker.addUptime(1)
    }

    /** New kills are the change of the bestiary count; a big jump (first read, another profile) is not counted. */
    private fun readBestiary() {
        val kills = TabListData.cleanLines.firstNotNullOfOrNull { line ->
            bestiaryPattern.matchMatcher(line) { group("kills").parseNumber()?.toLong() }
        } ?: return
        val last = lastBestiaryKills
        lastBestiaryKills = kills
        if (last == null || kills <= last) return
        val difference = kills - last
        if (difference > 50) return
        lastKill = SimpleTimeMark.now()
        tracker.modify {
            it.kills += difference
            it.sinceSorrow += difference
        }
    }

    @HandleEvent
    fun onWorldChange(event: WorldChangeEvent) {
        lastBestiaryKills = null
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
        if (!isActive()) return
        val lines = profit.display(config.shownItems, "Coins", stats = { data ->
            listOf(
                SimpleProfitTracker.Stat("Kills", "§e${data.kills.addSeparators()}"),
                SimpleProfitTracker.Stat("Since Sorrow", "§e${data.sinceSorrow.addSeparators()}"),
            )
        }, order = config.stats)
        config.position.renderLines(context, lines, "Ghost Tracker", title = "§lGhost Tracker")
    }

    private const val DWARVEN_MINES = "mining_3"
    private val AFK_TIMEOUT = 30.seconds
}
