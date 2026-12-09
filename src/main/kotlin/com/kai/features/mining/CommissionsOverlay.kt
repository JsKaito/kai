package com.kai.features.mining

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.data.ProfileStorageData
import com.kai.data.TabListData
import com.kai.events.inventory.InventoryOpenEvent
import com.kai.events.render.GuiRenderEvent
import com.kai.events.render.InventoryRenderEvent
import com.kai.events.render.SlotBackgroundEvent
import com.kai.module.KaiModule
import com.kai.ui.OverlayCell
import com.kai.ui.OverlayLine
import com.kai.utils.ItemUtils.getCleanLore
import com.kai.utils.SkyBlockUtils
import com.kai.utils.StringUtils.addSeparators
import net.minecraft.client.gui.GuiGraphicsExtractor
import kotlin.math.roundToInt

/**
 * The commissions of the island the player is on (Dwarven Mines with the Glacite Tunnels, or Crystal Hollows),
 * with their progress as an amount and a percentage. Hypixel's tab list only gives the percentage:
 * ```
 * Commissions:
 *  Mithril Miner: 45%
 *  Goblin Slayer: DONE
 * ```
 * so the amount comes from each commission's goal: [DEFAULT_GOALS], corrected with the goal written in the
 * Commissions menu (/commissions) whenever it is opened. Commissions of the area the player is in come first.
 */
@KaiModule
object CommissionsOverlay {
    private val config get() = Kai.config.mining.commissions

    /** Completed commissions in green in the Commissions menu. */
    @HandleEvent
    fun onSlotBackground(event: SlotBackgroundEvent) {
        if (!config.highlightCompleted || !SkyBlockUtils.inSkyBlock) return
        if (event.slot.container is net.minecraft.world.entity.player.Inventory) return
        if (event.screen.title.string != "Commissions" || event.slot.item.isEmpty) return
        if (event.slot.item.getCleanLore().any { it.trim() == "COMPLETED" }) event.highlight(0x8055FF55.toInt())
    }

    internal data class Commission(val name: String, val percent: Double, val done: Boolean)

    // Mithril Miner: 45% / Mithril Miner: 45.5% / Goblin Slayer: DONE
    private val tabLinePattern = Regex("(?<name>[A-Za-z0-9' -]+): (?:(?<percent>[\\d.]+)%|(?<done>DONE))")

    // Mine 350 Mithril Ore. / Kill 100 Goblins. (the first number of the description)
    private val goalNumberPattern = Regex("(?<!\\d)(\\d[\\d,]*)(?![\\d.]*%)")

    /** The Commissions widget of the tab list. */
    internal fun readCommissions(): List<Commission> {
        val lines = TabListData.cleanLines
        val start = lines.indexOfFirst { it == "Commissions:" }
        if (start < 0) return emptyList()
        val commissions = mutableListOf<Commission>()
        for (line in lines.drop(start + 1)) {
            val match = tabLinePattern.matchEntire(line) ?: break
            val done = match.groups["done"] != null
            val percent = if (done) 100.0 else match.groups["percent"]!!.value.toDoubleOrNull() ?: break
            commissions += Commission(match.groups["name"]!!.value.trim(), percent, done)
        }
        return commissions
    }

    /** Learns the goals written in the Commissions menu, like "Mine 350 Mithril Ore." under "Mithril Miner". */
    @HandleEvent
    fun onInventoryOpen(event: InventoryOpenEvent) {
        if (event.cleanInventoryName != "Commissions") return
        val goals = ProfileStorageData.profileSpecific?.commissionGoals ?: return
        val names = readCommissions().map { it.name }.toSet()
        for (item in event.items.values) {
            val lore = item.getCleanLore().map { it.trim() }
            for ((index, line) in lore.withIndex()) {
                if (line !in names) continue
                val goal = lore.drop(index + 1).take(3).firstNotNullOfOrNull { description ->
                    goalNumberPattern.find(description)?.value?.replace(",", "")?.toIntOrNull()
                } ?: continue
                if (goal > 0) goals[key(line)] = goal
            }
        }
    }

    private fun goalOf(name: String): Int? =
        ProfileStorageData.profileSpecific?.commissionGoals?.get(key(name)) ?: defaultGoal(name)

    private fun defaultGoal(name: String): Int? {
        val hollows = inHollows()
        (if (hollows) HOLLOWS_GOALS else DWARVEN_GOALS)[name]?.let { return it }
        return when {
            name.endsWith("Gemstone Collector") -> 1000
            !hollows && name.endsWith(" Mithril") -> 250
            !hollows && name.endsWith(" Titanium") -> 10
            else -> null
        }
    }

    /** Same names exist on both islands with different goals (Goblin Slayer). */
    private fun key(name: String) = "${if (inHollows()) "hollows" else "dwarven"}:$name"

    private fun inHollows() = SkyBlockUtils.currentIsland == CRYSTAL_HOLLOWS

    private fun isShown() = config.enabled && SkyBlockUtils.inSkyBlock && SkyBlockUtils.currentIsland in ISLANDS

    @HandleEvent
    fun onRender(event: GuiRenderEvent) = render(event.context)

    @HandleEvent
    fun onInventoryRender(event: InventoryRenderEvent) = render(event.context)

    private fun render(context: GuiGraphicsExtractor) {
        if (!isShown()) return
        val commissions = readCommissions()
        val lines = if (commissions.isEmpty()) {
            listOf(OverlayLine("§7Enable the Commissions widget in /tablist"))
        } else {
            val area = SkyBlockUtils.currentArea.orEmpty()
            commissions
                .sortedWith(compareByDescending<Commission> { area.isNotEmpty() && it.name.startsWith(area) }.thenBy { it.done })
                .map { line(it, here = area.isNotEmpty() && it.name.startsWith(area)) }
        }
        val title = if (inHollows()) "§lCrystal Hollows Commissions" else "§lDwarven Mines Commissions"
        config.position.renderLines(context, lines, "Commissions", title = title)
    }

    /** "Mithril Miner  [=====     ]  157/350  45%". */
    private fun line(commission: Commission, here: Boolean): OverlayLine {
        val nameColor = when {
            commission.done -> "§a"
            here -> "§e"
            else -> "§f"
        }
        val marker = if (here && !commission.done) "§e▸ " else ""
        // Every commission has the same three cells: bar, amount and percentage
        val cells = mutableListOf<OverlayCell>()
        if (config.progressBar) cells += OverlayCell.bar(commission.percent / 100, barColor(commission.percent))
        val goal = goalOf(commission.name)
        cells += if (goal != null) {
            val current = if (commission.done) goal else (goal * commission.percent / 100).roundToInt().coerceAtMost(goal)
            OverlayCell("§f${current.addSeparators()}§8/§7${goal.addSeparators()}")
        } else {
            // Unknown goal until /commissions is opened once
            OverlayCell("§8?/?")
        }
        val percent = if (commission.done) "§a§lDONE" else "${percentColor(commission.percent)}${formatPercent(commission.percent)}%"
        cells += OverlayCell(percent)
        return OverlayLine("$marker$nameColor${commission.name}", cells = cells)
    }

    private fun barColor(percent: Double) = when {
        percent >= 100 -> 0xFF55FF55.toInt()
        percent >= 75 -> 0xFF2FBF4F.toInt()
        percent >= 50 -> 0xFFFFD84A.toInt()
        percent >= 25 -> 0xFFFFA43A.toInt()
        else -> 0xFFFF5555.toInt()
    }

    private fun formatPercent(percent: Double) =
        if (percent % 1.0 == 0.0) percent.toInt().toString() else "%.1f".format(percent)

    private fun percentColor(percent: Double) = when {
        percent >= 100 -> "§a"
        percent >= 75 -> "§2"
        percent >= 50 -> "§e"
        percent >= 25 -> "§6"
        else -> "§c"
    }

    private const val CRYSTAL_HOLLOWS = "crystal_hollows"
    private val ISLANDS = setOf("mining_3", CRYSTAL_HOLLOWS, "mineshaft")

    /** Goals of the Dwarven Mines and Glacite Tunnels commissions, until the menu says otherwise. */
    private val DWARVEN_GOALS = mapOf(
        "Mithril Miner" to 350,
        "Titanium Miner" to 15,
        "Goblin Slayer" to 100,
        "Glacite Walker Slayer" to 50,
        "Ice Walker Slayer" to 50,
        "Treasure Hoarder Puncher" to 10,
        "Star Sentry Puncher" to 10,
        "Powder Ghast Puncher" to 5,
        "Golden Goblin Slayer" to 1,
        "Goblin Raid" to 1,
        "Goblin Raid Slayer" to 20,
        "Raffle" to 1,
        "Lucky Raffle" to 20,
        "2x Mithril Powder Collector" to 500,
        "Glacite Collector" to 1000,
        "Umber Collector" to 1000,
        "Tungsten Collector" to 1000,
        "Mineshaft Explorer" to 1,
        "Corpse Looter" to 2,
        "Scrap Collector" to 1,
    )

    /** Goals of the Crystal Hollows commissions, until the menu says otherwise. */
    private val HOLLOWS_GOALS = mapOf(
        "Hard Stone Miner" to 1000,
        "Chest Looter" to 3,
        "Goblin Slayer" to 13,
        "Team Treasurite Member Slayer" to 13,
        "Yog Slayer" to 13,
        "Automaton Slayer" to 13,
        "Sludge Slayer" to 25,
        "Thyst Slayer" to 5,
        "Corleone Slayer" to 1,
        "Boss Corleone Slayer" to 1,
        "Crystal Hunter" to 1,
    )
}
