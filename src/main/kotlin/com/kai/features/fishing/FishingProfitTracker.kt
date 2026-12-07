package com.kai.features.fishing

import com.kai.utils.tracker.TrackerEditScreen
import com.google.gson.annotations.Expose
import com.kai.Kai
import com.kai.config.ConfigManager
import com.kai.api.event.HandleEvent
import com.kai.data.ProfileStorageData
import com.kai.data.repo.RepoManager
import com.kai.events.RepositoryReloadEvent
import com.kai.events.chat.ChatMessageEvent
import com.kai.events.minecraft.SecondPassedEvent
import com.kai.events.minecraft.TickEvent
import com.kai.events.minecraft.WorldChangeEvent
import com.kai.events.render.GuiRenderEvent
import com.kai.events.render.InventoryRenderEvent
import com.kai.events.skyblock.ItemAddEvent
import com.kai.module.KaiModule
import com.kai.utils.ChatUtils
import com.kai.utils.RegexUtils.matchMatcher
import com.kai.utils.SimpleTimeMark
import com.kai.utils.SkyBlockUtils
import com.kai.utils.StringUtils.addSeparators
import com.kai.utils.repopatterns.RepoPattern
import com.kai.utils.tracker.ItemTrackerData
import com.kai.utils.tracker.SimpleProfitTracker
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Like SkyHanni's Fishing Profit Tracker: everything fished up while fishing.
 * - Items: those of constants/FishingProfitItems.json gained (inventory or sacks) while fishing.
 * - Coins: "GOOD CATCH! You caught 36,064 Coins!".
 * - Catches: every sea creature (its message from constants/SeaCreatures.json), and every reel-in that gave items.
 * Shown while fishing (a bobber was out in the last minute).
 */
@KaiModule
object FishingProfitTracker {
    private val config get() = Kai.config.fishing.profitTracker

    class Data : ItemTrackerData() {
        @Expose var catches: Long = 0

        override fun reset() {
            super.reset()
            catches = 0
        }
    }

    /** A fishing spot with its own tracker: the liquid you fish in or, on some islands, the island itself. */
    enum class Spot(val displayName: String, val island: String?, val categories: Set<String>) {
        WATER("Water Fishing", null, setOf("Water")),
        LAVA("Lava Fishing", null, setOf("Lava")),
        WINTER("Winter Island Fishing", "winter", setOf("Winter Island")),
        CRYSTAL_HOLLOWS("Crystal Hollows Fishing", "crystal_hollows", setOf("Crystal Hollows")),
        DWARVEN_MINES("Dwarven Mines Fishing", "mining_3", setOf("Dwarven Mines")),
        BAYOU("Backwater Bayou Fishing", "fishing_1", setOf("Backwater Bayou")),
        LOTUS_ATOLL("Lotus Atoll Fishing", "lotus_atoll", setOf("Lotus Atoll")),
        TORRHUS_CANYON("Torrhus Canyon Fishing", "foraging_3", setOf("Torrhus Canyon")),

        /** Moonglade Marsh, where The Loch Emperor and Nessie live. It has no items of its own, only the water ones. */
        LOCH("Loch Fishing", "foraging_2", emptySet()),
    }

    /** One tracker per spot, each saved on its own in the profile. */
    val profits: Map<Spot, SimpleProfitTracker<Data>> = Spot.entries.associateWith { spot ->
        SimpleProfitTracker(
            "${spot.displayName} Tracker",
            { ProfileStorageData.profileSpecific?.fishingTrackers?.getOrPut(spot.name) { Data() } },
            ::Data,
        )
    }

    /** Where you are fishing now: the island if it has its own spot, otherwise lava or water. */
    fun currentSpot(): Spot =
        Spot.entries.firstOrNull { it.island != null && it.island == SkyBlockUtils.currentIsland }
            ?: if (lastInLava == true) Spot.LAVA else Spot.WATER

    private val profit get() = profits.getValue(currentSpot())
    private val tracker get() = profit.tracker

    class ItemsJson {
        @Expose val categories: Map<String, List<String>> = emptyMap()
    }

    private var categories = mapOf<String, Set<String>>()
    private var seaCreatureMessages = setOf<String>()

    /** What the bobber floated in the last time it was out: true lava, false water, null unknown. */
    private var lastInLava: Boolean? = null

    /** Categories that are always possible, wherever and in whatever you fish. Trophy fish are not tracked. */
    private val alwaysCategories = setOf("General", "Junk", "Fishing Festival", "Spooky Festival")
    private val untrackedCategories = setOf("Trophy Fish", "Trophy Frog")

    /**
     * Only the items of where you are fishing: the ones of the liquid your bobber is in (water or lava), of the spot
     * (island) and the general ones. Water items are not counted while fishing in lava, and the other way around.
     */
    private fun isAllowed(id: String, spot: Spot): Boolean {
        if (!config.onlySpotItems) {
            return categories.any { (name, items) -> name !in untrackedCategories && id in items }
        }
        val allowed = mutableSetOf<String>().apply {
            addAll(alwaysCategories)
            addAll(spot.categories)
            when (lastInLava) {
                true -> add("Lava")
                false -> add("Water")
                null -> addAll(listOf("Water", "Lava"))
            }
        }
        return allowed.any { id in categories[it].orEmpty() }
    }

    private var resetAllRequested = SimpleTimeMark.farPast()

    /** Danger zone: the session of every spot. */
    fun resetAllSessions() {
        profits.values.forEach { it.tracker.session.reset() }
        ChatUtils.chat("Fishing trackers: every session reset.")
    }

    /** Danger zone: the total of the spot you fish in. Click twice. */
    fun resetCurrentTotal() = profit.resetTotal()

    /** Danger zone: the total of every spot on this profile. Click twice within 5 seconds. */
    fun resetAllTotals() {
        val storage = ProfileStorageData.profileSpecific ?: return ChatUtils.error("The profile is not loaded yet.")
        if (resetAllRequested.passedSince() > 5.seconds) {
            resetAllRequested = SimpleTimeMark.now()
            ChatUtils.chat("§eClick Reset again within 5 seconds to clear the total of every fishing tracker on this profile.")
            return
        }
        resetAllRequested = SimpleTimeMark.farPast()
        storage.fishingTrackers.clear()
        ConfigManager.saveStorage()
        ChatUtils.chat("Every fishing tracker total reset.")
    }

    /** Every item a spot can give, for the item editor: the general ones, the spot's and its liquid's. */
    private fun knownItems(spot: Spot): Set<String> {
        val names = alwaysCategories + spot.categories +
            if (spot == Spot.LAVA || spot == Spot.DWARVEN_MINES || spot == Spot.CRYSTAL_HOLLOWS) "Lava" else "Water"
        return names.flatMap { categories[it].orEmpty() }.toSet()
    }

    /** Opens the item editor with a page per spot, starting at the one you fish in. */
    fun openEditor() {
        val pages = Spot.entries.map { spot ->
            TrackerEditScreen.Page(spot.displayName, { knownItems(spot) }, { profits.getValue(spot).tracker.total })
        }
        TrackerEditScreen.open("Fishing Trackers", pages, Spot.entries.indexOf(currentSpot()))
    }

    init {
        load()
    }

    private fun load() {
        RepoManager.getConstant<ItemsJson>("FishingProfitItems")?.let { json ->
            categories = json.categories.mapValues { it.value.toSet() }
        }
        seaCreatureMessages = readCreatureMessages()
    }

    private fun readCreatureMessages(): Set<String> {
        val json = RepoManager.getConstant<com.google.gson.JsonObject>("SeaCreatures") ?: return emptySet()
        return json.entrySet().flatMap { (_, island) ->
            island.asJsonObject.getAsJsonObject("sea_creatures")?.entrySet()?.mapNotNull { (_, creature) ->
                creature.asJsonObject.get("chat_message")?.asString
            }.orEmpty()
        }.toSet()
    }

    @HandleEvent
    fun onRepoReload(event: RepositoryReloadEvent) = load()

    /**
     * REGEX-TEST: ⛃ GOOD CATCH! You caught 36,064 Coins!
     * REGEX-TEST: ⛃ GREAT CATCH! You caught 133,431 Coins!
     */
    private val coinsPattern by RepoPattern.pattern(
        "fishing.tracker.coins",
        ".*CATCH! You caught (?<coins>[\\d,]+) Coins!",
    )

    private var lastBobber = SimpleTimeMark.farPast()
    private var hadBobber = false
    private var lastReelIn = SimpleTimeMark.farPast()
    private var reelInCounted = true

    private fun isFishing() = lastBobber.passedSince() < 60.seconds

    /** Drops of a sea creature come after the fight, which can take a while after the last cast. */
    private fun fishedRecently() = lastBobber.passedSince() < 3.minutes

    @HandleEvent
    fun onTick(event: TickEvent) {
        if (!SkyBlockUtils.inSkyBlock) return
        val bobber = Minecraft.getInstance().player?.fishing
        val hasBobber = bobber != null
        if (bobber != null) {
            lastBobber = SimpleTimeMark.now()
            if (bobber.isInLava) lastInLava = true else if (bobber.isInWater) lastInLava = false
        }
        if (hadBobber && !hasBobber) {
            lastReelIn = SimpleTimeMark.now()
            reelInCounted = false
        }
        hadBobber = hasBobber
    }

    @HandleEvent
    fun onItemAdd(event: ItemAddEvent) {
        if (!config.enabled || !fishedRecently()) return
        // Something that arrives in bulk (a cancelled bazaar order, the stash) is not fished
        if (config.maxItemsAtOnce > 0 && event.amount > config.maxItemsAtOnce) return
        if (!isAllowed(event.id, currentSpot())) return
        tracker.addItem(event.id, event.name, event.amount)
        // The first item after reeling in is one catch
        if (!reelInCounted && lastReelIn.passedSince() < 1500.milliseconds) {
            reelInCounted = true
            tracker.modify { it.catches++ }
        }
    }

    @HandleEvent
    fun onChat(event: ChatMessageEvent) {
        if (!config.enabled || !SkyBlockUtils.inSkyBlock) return
        val message = event.cleanMessage.trim()
        coinsPattern.matchMatcher(message) {
            group("coins").replace(",", "").toLongOrNull()?.let(tracker::addCoins)
            return
        }
        if (isFishing() && message in seaCreatureMessages) {
            reelInCounted = true
            tracker.modify { it.catches++ }
        }
    }

    @HandleEvent
    fun onSecondPassed(event: SecondPassedEvent) {
        if (config.enabled && lastBobber.passedSince() < 10.seconds) tracker.addUptime(1)
    }

    @HandleEvent
    fun onWorldChange(event: WorldChangeEvent) {
        hadBobber = false
        lastInLava = null
        lastBobber = SimpleTimeMark.farPast()
    }

    /** For party chat (!profit fishing): this session. */
    fun partySummary(total: Boolean): String {
        val data = (if (total) tracker.total else tracker.session) ?: return "The profile is not loaded yet."
        val label = currentSpot().displayName.replace(" Fishing", " fishing profit") + if (total) " (total)" else " (session)"
        return profit.partyLine(label, data, extra = "${data.catches.addSeparators()} catches")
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
        if (!config.enabled || !SkyBlockUtils.inSkyBlock || !isFishing()) return
        val spot = currentSpot()
        val lines = profits.getValue(spot).display(config.shownItems, "Fished Coins", stats = {
            listOf(
                SimpleProfitTracker.Stat("Catches", "§e${it.catches.addSeparators()}"),
            )
        }, order = config.stats)
        config.position.renderLines(context, lines, "Fishing Profit Tracker", title = "§l${spot.displayName} Tracker")
    }
}
