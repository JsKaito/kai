package com.kai.features.mining

import com.kai.utils.tracker.TrackerEditScreen
import com.google.gson.annotations.Expose
import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.data.ItemPriceApi
import com.kai.data.ProfileStorageData
import com.kai.events.chat.ChatMessageEvent
import com.kai.events.minecraft.SecondPassedEvent
import com.kai.events.minecraft.WorldChangeEvent
import com.kai.events.render.GuiRenderEvent
import com.kai.events.render.InventoryRenderEvent
import com.kai.module.KaiModule
import com.kai.utils.ChatUtils
import com.kai.utils.ItemNameResolver
import com.kai.utils.RegexUtils.groupOrNull
import com.kai.utils.RegexUtils.matchMatcher
import com.kai.utils.RegexUtils.matches
import com.kai.utils.SkyBlockUtils
import com.kai.utils.StringUtils.addSeparators
import com.kai.utils.repopatterns.RepoPattern
import com.kai.utils.tracker.ItemTrackerData
import com.kai.utils.tracker.ItemTracker
import com.kai.utils.tracker.SimpleProfitTracker
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent

/**
 * Like SkyHanni's Crystal Nucleus Tracker: the loot of each Crystal Nucleus run, minus the Jungle Key and the parts
 * given to the Professor (six Robot Parts, or one Precursor Apparatus). Hypixel lists the loot in chat:
 * ```
 *   CRYSTAL NUCLEUS LOOT BUNDLE
 *     REWARDS
 *     Flawless Amber Gemstone
 *     Jungle Heart
 *     Gemstone Powder x3,000
 * ▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬
 * ```
 * Powder is not an item and is skipped. A Bal pet found by the player is added too.
 */
@KaiModule
object CrystalNucleusTracker {
    private val config get() = Kai.config.mining.crystalNucleusTracker

    class Data : ItemTrackerData() {
        @Expose var runs: Long = 0

        override fun reset() {
            super.reset()
            runs = 0
        }
    }

    val profit = SimpleProfitTracker("Crystal Nucleus Tracker", { ProfileStorageData.profileSpecific?.crystalNucleusTracker }, ::Data)

    /** Opens the item editor: only the items the tracker already has can be changed. */
    fun openEditor() = TrackerEditScreen.open(
        "Crystal Nucleus Tracker",
        TrackerEditScreen.Page("Crystal Nucleus", { emptyList() }, { profit.tracker.total }),
    )
    private val tracker get() = profit.tracker

    // REGEX-TEST: "  CRYSTAL NUCLEUS LOOT BUNDLE"
    private val startPattern by RepoPattern.pattern("mining.nucleus.loot.start", "\\s*CRYSTAL NUCLEUS LOOT BUNDLE.*")

    // REGEX-TEST: "▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬"
    private val endPattern by RepoPattern.pattern("mining.nucleus.loot.end", "▬{64}")

    /**
     * REGEX-TEST: "    Flawless Amber Gemstone"
     * REGEX-TEST: "    Gemstone Powder x3,000"
     * REGEX-TEST: "    2x Jungle Heart"
     */
    private val lootPattern by RepoPattern.pattern(
        "mining.nucleus.loot.item",
        " {4}(?:(?<before>[\\d,]+)x )?(?<name>.+?)(?: x(?<after>[\\d,]+))?",
    )

    /**
     * REGEX-TEST: [MVP+] Someone has obtained [Lvl 1] Bal!
     * REGEX-TEST: Someone has obtained [Lvl 1] Bal!
     */
    private val balPattern by RepoPattern.pattern(
        "mining.nucleus.bal",
        "(?:\\[[^]]+] )?(?<player>\\w+) has obtained \\[Lvl 1] Bal!",
    )

    private var inLoot = false
    private val loot = mutableListOf<Triple<String, String, Int>>()

    private fun inHollows() = SkyBlockUtils.inSkyBlock && SkyBlockUtils.currentIsland == CRYSTAL_HOLLOWS

    @HandleEvent
    fun onChat(event: ChatMessageEvent) {
        if (!config.enabled || !inHollows()) return
        val message = event.cleanMessage
        balPattern.matchMatcher(message) {
            if (!group("player").equals(Minecraft.getInstance().user.name, ignoreCase = true)) return@matchMatcher
            // The color of "Bal" in the real message says the rarity: gold Legendary, purple Epic
            val legendary = event.message.contains("§6Bal")
            tracker.addItem(if (legendary) "BAL;4" else "BAL;3", if (legendary) "§6Bal" else "§5Bal", 1)
            return
        }
        if (startPattern.matches(message)) {
            inLoot = true
            loot.clear()
            return
        }
        if (!inLoot) return
        if (endPattern.matches(message)) {
            inLoot = false
            tracker.modify { it.runs++ }
            for ((id, name, amount) in loot) tracker.addItem(id, "§f$name", amount)
            if (config.profitPerRun) sendRunProfit()
            loot.clear()
            return
        }
        lootPattern.matchMatcher(message) {
            val name = group("name").trim()
            if (name.contains(" Powder") || name == "REWARDS") return@matchMatcher
            val amount = (groupOrNull("before") ?: groupOrNull("after"))?.replace(",", "")?.toIntOrNull() ?: 1
            val id = ItemNameResolver.toId(name)
            if (ItemPriceApi.getPrice(id) == null) return@matchMatcher
            loot += Triple(id, name, amount)
        }
    }

    /** Where the player was a second ago and when they last moved: time counts while you play in the Hollows, not AFK. */
    private var lastPosition: net.minecraft.world.phys.Vec3? = null
    private var lastMove = com.kai.utils.SimpleTimeMark.farPast()

    @HandleEvent
    fun onSecond(event: SecondPassedEvent) {
        if (!config.enabled || !inHollows()) return
        val position = Minecraft.getInstance().player?.position() ?: return
        if (lastPosition?.let { it.distanceToSqr(position) > 0.01 } != false) lastMove = com.kai.utils.SimpleTimeMark.now()
        lastPosition = position
        if (lastMove.passedSince().inWholeSeconds < AFK_SECONDS) tracker.addUptime(1)
    }

    private const val AFK_SECONDS = 60L

    @HandleEvent
    fun onWorldChange(event: WorldChangeEvent) {
        lastPosition = null
        inLoot = false
        loot.clear()
    }

    /** "Profit for Crystal Nucleus Run: 1.2M", with the loot and costs of the run on hover. */
    private fun sendRunProfit() {
        val lines = mutableListOf<Pair<Component, Double>>()
        for ((id, name, amount) in loot) {
            val value = price(id) * amount
            val line = Component.literal("§eFound §f${amount.addSeparators()}x $name §7(")
                .append(ItemTracker.coinsComponent(value))
                .append(Component.literal("§7)"))
            lines += line to value
        }
        for (cost in costs(Data().apply { runs = 1 })) {
            val line = Component.literal("§cCost: §f${cost.amount}x ${cost.name} §7(")
                .append(ItemTracker.coinsComponent(-cost.coins))
                .append(Component.literal("§7)"))
            lines += line to -cost.coins
        }
        val total = lines.sumOf { it.second }
        val message = Component.literal("§eProfit for Crystal Nucleus Run§e: ").append(ItemTracker.coinsComponent(total))
        val hover = Component.empty()
        lines.sortedByDescending { it.second }.forEachIndexed { index, (line, _) ->
            if (index > 0) hover.append("\n")
            hover.append(line)
        }
        hover.append("\n\n").append(message.copy())
        ChatUtils.chat(message.withStyle { it.withHoverEvent(HoverEvent.ShowText(hover)) })
    }

    private fun costs(data: Data): List<SimpleProfitTracker.Cost> {
        val runs = data.runs
        val key = SimpleProfitTracker.Cost("JUNGLE_KEY", "Jungle Keys", runs, price("JUNGLE_KEY") * runs)
        // The parts are always given as a Precursor Apparatus
        val parts = SimpleProfitTracker.Cost("PRECURSOR_APPARATUS", "Precursor Apparatus", runs, price("PRECURSOR_APPARATUS") * runs)
        return listOf(key, parts)
    }

    private fun price(id: String) = ItemPriceApi.getPrice(id) ?: 0.0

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
        if (!config.enabled || !inHollows()) return
        if (!config.showOutsideNucleus && SkyBlockUtils.currentArea != "Crystal Nucleus") return
        val lines = profit.display(
            config.shownItems,
            "Coins",
            costs = ::costs,
            stats = { listOf(SimpleProfitTracker.Stat("Runs", "§e${it.runs.addSeparators()}")) },
            order = config.stats,
        )
        config.position.renderLines(context, lines, "Crystal Nucleus Tracker", title = "§lCrystal Nucleus Tracker")
    }

    private const val CRYSTAL_HOLLOWS = "crystal_hollows"
    private val ROBOT_PARTS = listOf(
        "CONTROL_SWITCH", "ELECTRON_TRANSMITTER", "FTX_3070", "ROBOTRON_REFLECTOR", "SUPERLITE_MOTOR", "SYNTHETIC_HEART",
    )
}
