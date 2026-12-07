package com.kai.features.experiments

import com.kai.utils.tracker.TrackerEditScreen
import com.google.gson.annotations.Expose
import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.data.InventoryData
import com.kai.data.ItemAddManager
import com.kai.data.ProfileStorageData
import com.kai.events.chat.ChatMessageEvent
import com.kai.events.inventory.InventoryCloseEvent
import com.kai.events.inventory.InventoryEvent
import com.kai.events.inventory.InventoryOpenEvent
import com.kai.events.inventory.InventoryUpdatedEvent
import com.kai.events.inventory.SlotClickEvent
import com.kai.events.render.ContainerRenderEvent
import com.kai.module.KaiModule
import com.kai.utils.DelayedRun
import com.kai.utils.ItemUtils.getInternalName
import com.kai.utils.ItemUtils.getLore
import com.kai.utils.SkyBlockUtils
import com.kai.utils.StringUtils.addSeparators
import com.kai.utils.StringUtils.removeColor
import com.kai.utils.tracker.ItemTrackerData
import com.kai.utils.tracker.SimpleProfitTracker
import kotlin.time.Duration.Companion.milliseconds

/**
 * Like SkyHanni's Experiments Profit Tracker: what you get from the experiments, read from the "Experiment Over" menu
 * when you close it (Decline clears it): items, Enchanting XP and Guardian pets. Also counts the experiments done
 * (Superpairs) and the bits spent on bonus charges. Shown in the Experimentation Table menus.
 */
@KaiModule
object ExperimentsProfitTracker {
    private val config get() = Kai.config.experiments.profitTracker

    class Data : ItemTrackerData() {
        @Expose var experimentsDone: Long = 0
        @Expose var xpGained: Long = 0
        @Expose var bitCost: Long = 0
        /** Superpairs done since the last one that gave an ultra-rare reward. */
        @Expose var sinceUltraRare: Long = 0

        override fun reset() {
            super.reset()
            experimentsDone = 0
            xpGained = 0
            bitCost = 0
            sinceUltraRare = 0
        }
    }

    val profit = SimpleProfitTracker("Experiments Profit Tracker", { ProfileStorageData.profileSpecific?.experimentsProfitTracker }, ::Data)

    /** Opens the item editor: only the items the tracker already has can be changed. */
    fun openEditor() = TrackerEditScreen.open(
        "Experiments Profit Tracker",
        TrackerEditScreen.Page("Experiments", { emptyList() }, { profit.tracker.total }),
    )
    private val tracker get() = profit.tracker

    private const val ADDONS_OVER_DATA_SLOT = 11
    private const val SUPERPAIRS_OVER_DATA_SLOT = 13

    private val renewPattern = Regex("""☕ You bought a bonus charge for the Experimentation Table! \((?<current>\d)/3\)""")
    private val rewardsStartPattern = Regex("""§7Rewards:""")
    private val rewardsEndPattern = Regex("""§eClick to claim rewards!""")
    private val rewardPattern = Regex("""§8 \+(?:§.| )*(?:\[Lvl \d+] )?(?<reward>.*?)(?=\s\((?:Stakes|Pairs)\)|$)(?:\s\((?:Stakes|Pairs)\))?""")
    private val guardianPattern = Regex("""§(?<color>[956d])Guardian.*""")
    private val xpPattern = Regex("""(?:§.)*(?<amount>[\d,]+[MBk]?) Enchanting Exp""")
    private val bottlePattern = Regex("""(?:Colossal |Titanic |Grand )?Experience Bottle""")
    private val enchantPattern = Regex("""(?<name>.+) (?<level>[IVXL]+)""")

    private class Pending(val superpairs: Boolean, val xp: Long, val loot: Map<String, Pair<String, Int>>)

    private var queued: Pending? = null

    /**
     * The ultra-rare rewards uncovered in this Superpairs, by the name the rewards list gives them ("Smite VII"):
     * books and items shown with the ULTRA-RARE header, and the ultra-rare items Hypixel shows without it
     * (SkyHanni's repo list).
     */
    private val ultraRareNames = mutableSetOf<String>()
    private val ultraRareItems = setOf(
        "SEVERED_PINCER", "ENDSTONE_IDOL", "ENSNARED_SNAIL", "GOLDEN_BOUNTY", "SEVERED_HAND", "GOLD_BOTTLE_CAP",
        "CHAIN_END_TIMES", "OCTOPUS_TENDRIL", "TROUBLED_BUBBLE", "PESTHUNTING_GUIDE", "FATEFUL_STINGER", "VIBRANT_CORAL",
    )
    private var lastLoreHash = 0
    private var currentLoreHash = 0

    @HandleEvent
    fun onChat(event: ChatMessageEvent) {
        if (!SkyBlockUtils.inSkyBlock) return
        val match = renewPattern.matchEntire(event.cleanMessage) ?: return
        val bits = when (match.groups["current"]!!.value.toInt()) {
            1 -> 150
            2 -> 300
            else -> 500
        }
        tracker.modify { it.bitCost += bits }
    }

    @HandleEvent
    fun onOpen(event: InventoryOpenEvent) {
        scanUltraRare(event)
        tryReadExperimentOver(event)
    }

    @HandleEvent
    fun onUpdated(event: InventoryUpdatedEvent) {
        scanUltraRare(event)
        tryReadExperimentOver(event)
    }

    private fun scanUltraRare(event: InventoryEvent) {
        if (event.cleanInventoryName == "Experimentation Table") ultraRareNames.clear()
        if (!ExperimentationTableApi.inSuperpairs) return
        for (item in event.items.values) {
            val lore = item.getLore()
            val header = lore.firstOrNull()?.removeColor()?.contains("ULTRA-RARE") == true
            if (!header && item.getInternalName() !in ultraRareItems) continue
            ultraRareNames += item.hoverName.string.removeColor().trim()
            lore.getOrNull(2)?.removeColor()?.trim()?.takeIf { it.isNotEmpty() }?.let { ultraRareNames += it }
        }
    }

    private fun tryReadExperimentOver(event: InventoryEvent) {
        if (!ExperimentationTableApi.expOverInventoryPattern.matches(event.cleanInventoryName)) return
        val superpairs = ExperimentationTableApi.currentExperimentType == ExperimentationTableApi.ExperimentationTaskType.SUPERPAIRS ||
            event.cleanInventoryName.startsWith("Superpairs")
        val item = event.items[if (superpairs) SUPERPAIRS_OVER_DATA_SLOT else ADDONS_OVER_DATA_SLOT] ?: return
        val lore = item.getLore().takeIf { it.isNotEmpty() } ?: return
        val hash = lore.hashCode()
        if (hash == lastLoreHash || hash == currentLoreHash) return
        currentLoreHash = hash

        val start = lore.indexOfFirst { rewardsStartPattern.matches(it) } + 1
        val end = lore.indexOfFirst { rewardsEndPattern.matches(it) } - 1
        if (start <= 0 || end < start) return

        var xp = 0L
        val loot = mutableMapOf<String, Pair<String, Int>>()
        for (line in lore.subList(start, end)) {
            val reward = rewardPattern.matchEntire(line)?.groups?.get("reward")?.value ?: continue
            if (reward.endsWith("Superpairs clicks")) continue
            guardianPattern.matchEntire(reward)?.let {
                val rarity = when (it.groups["color"]!!.value) { "9" -> 2; "5" -> 3; "6" -> 4; else -> 5 }
                loot.merge("GUARDIAN;$rarity", "Guardian" to 1) { a, b -> a.first to a.second + b.second }
                continue
            }
            xpPattern.matchEntire(reward)?.let {
                xp += parseAmount(it.groups["amount"]!!.value)
                continue
            }
            val (id, name) = idOf(reward.removeColor().trim())
            loot.merge(id, name to 1) { a, b -> a.first to a.second + b.second }
        }
        queued = Pending(superpairs, xp, loot)
    }

    /** "Smite VII" -> SMITE;7, "Titanic Experience Bottle" -> TITANIC_EXP_BOTTLE, anything else by its name. */
    private fun idOf(name: String): Pair<String, String> {
        if (bottlePattern.matches(name)) return name.uppercase().replace("EXPERIENCE", "EXP").replace(" ", "_") to name
        enchantPattern.matchEntire(name)?.let {
            val level = romanToInt(it.groups["level"]!!.value)
            if (level > 0) return "${it.groups["name"]!!.value.uppercase().replace(" ", "_")};$level" to name
        }
        return ItemAddManager.nameToId(name) to name
    }

    private fun romanToInt(roman: String): Int {
        val values = mapOf('I' to 1, 'V' to 5, 'X' to 10, 'L' to 50)
        var total = 0
        for ((i, c) in roman.withIndex()) {
            val value = values[c] ?: return 0
            total += if (i + 1 < roman.length && values.getValue(roman[i + 1]) > value) -value else value
        }
        return total
    }

    private fun parseAmount(text: String): Long {
        val number = text.trimEnd('M', 'B', 'k').replace(",", "").toDoubleOrNull() ?: return 0
        val factor = when (text.last()) {
            'k' -> 1_000.0
            'M' -> 1_000_000.0
            'B' -> 1_000_000_000.0
            else -> 1.0
        }
        return (number * factor).toLong()
    }

    @HandleEvent
    fun onSlotClick(event: SlotClickEvent) {
        if (event.item?.hoverName?.string == "Decline") {
            queued = null
            ultraRareNames.clear()
        }
    }

    @HandleEvent
    fun onClose(event: InventoryCloseEvent) {
        if (currentLoreHash != 0) {
            lastLoreHash = currentLoreHash
            currentLoreHash = 0
        }
        DelayedRun.runDelayed(150.milliseconds) {
            // An early close before the menu is really closed
            val open = InventoryData.openInventoryName?.removeColor()
            if (open != null && ExperimentationTableApi.expOverInventoryPattern.matches(open)) return@runDelayed
            val pending = queued ?: return@runDelayed
            queued = null
            val ultraRare = pending.loot.any { (id, entry) -> id in ultraRareItems || entry.first in ultraRareNames }
            ultraRareNames.clear()
            if (!config.enabled) return@runDelayed
            tracker.modify {
                if (pending.superpairs) {
                    it.experimentsDone++
                    it.sinceUltraRare = if (ultraRare) 0 else it.sinceUltraRare + 1
                }
                it.xpGained += pending.xp
            }
            for ((id, entry) in pending.loot) tracker.addItem(id, entry.first, entry.second)
        }
    }

    @HandleEvent
    fun onRender(event: ContainerRenderEvent) {
        if (!config.enabled || !SkyBlockUtils.inSkyBlock || !ExperimentationTableApi.inTable) return
        val lines = profit.display(config.shownItems, "Coins", stats = {
            listOf(
                SimpleProfitTracker.Stat("Experiments Done", "§a${it.experimentsDone.addSeparators()}"),
                SimpleProfitTracker.Stat("Since Last Ultra-Rare Drop", "§e${it.sinceUltraRare.addSeparators()}"),
                SimpleProfitTracker.Stat("Enchanting Exp", "§b${it.xpGained.addSeparators()}"),
                SimpleProfitTracker.Stat("Bits Spent", "§b${it.bitCost.addSeparators()}"),
            )
        }, order = config.stats, times = false)
        config.position.renderLines(event.context, lines, "Experiments Profit Tracker", title = "§lExperiments Profit Tracker")
    }
}
