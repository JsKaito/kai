package com.kai.features.mining

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.events.inventory.InventoryCloseEvent
import com.kai.events.inventory.InventoryEvent
import com.kai.events.inventory.InventoryOpenEvent
import com.kai.events.inventory.InventoryUpdatedEvent
import com.kai.events.inventory.ToolTipEvent
import com.kai.events.render.SlotBackgroundEvent
import com.kai.events.render.SlotForegroundEvent
import com.kai.module.KaiModule
import com.kai.utils.ItemUtils.getCleanLore
import com.kai.utils.ItemUtils.getCleanName
import com.kai.utils.ItemUtils.getLore
import com.kai.utils.StringUtils.addSeparators
import com.kai.utils.StringUtils.removeColor
import net.minecraft.client.Minecraft
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.pow

/**
 * Help to level up the perks of the Heart of the Mountain (/hotm) and the Heart of the Forest (/hotf), like SkyHanni's
 * PowderPerHotmPerk / WhispersPerHotfPerk and HotxFeatures:
 * - perks highlighted green when enabled, red when disabled and gray when locked
 * - the level of each perk as its item amount, and the unused tokens on the heart
 * - in a perk's tooltip: the powder (or whispers) spent on it out of what all its levels cost, the powder you have,
 *   and with Shift held, what the next 10 levels cost
 * Levels are read from the perks' descriptions when the menu opens; the powder and tokens from the heart.
 */
@KaiModule
object HotxPerks {
    private val hotm get() = Kai.config.mining.hotm
    private val hotf get() = Kai.config.foraging.hotf

    enum class Powder(val displayName: String, val color: String) {
        MITHRIL("Mithril", "§2"),
        GEMSTONE("Gemstone", "§d"),
        GLACITE("Glacite", "§b"),
    }

    enum class Tree(
        val title: String,
        val heart: String,
        val currency: String,
        val notUnlocked: Regex,
        val level: Regex,
        val tokens: Regex,
    ) {
        HOTM(
            "Heart of the Mountain", "Heart of the Mountain", "Powder",
            Regex("Requires.*|.*Mountain!|Click to unlock!"),
            Regex("(?:§.)*§(.)Level (\\d+).*"),
            Regex("Token of the Mountain: (\\d+)"),
        ),
        HOTF(
            "Heart of the Forest", "Heart of the Forest", "Whispers",
            Regex("Requires.*|.*Forest!|Click to unlock!"),
            Regex("(?:§.)*()Level (\\d+).*"),
            Regex("Tokens of the Forest: (\\d+)"),
        ),
    }

    /** A perk: its name in the menu, its last level, what each level costs and in which powder. */
    class Perk(val tree: Tree, val guiName: String, var maxLevel: Int, var costFun: ((Int) -> Double)? = null, val powder: Powder? = null) {
        /** A perk the mod has no data of (like the Desert Whispers ones): its cost is worked out from its tooltip. */
        var guessed = false

        /** The level bought (without the Blue Egg's +1). */
        var rawLevel = 0
        var effectiveLevel = 0
        var enabled = false
        var unlocked = false
        val activeLevel: Int get() = if (enabled) effectiveLevel else 0
        val isMaxLevel: Boolean get() = maxLevel > 0 && effectiveLevel >= maxLevel

        /** What the next level costs, or null for perks that are not bought with powder. */
        fun levelUpCost(): Double? = costFun?.invoke(rawLevel)

        /** What every level up to [level] costs together (level 1 is free). */
        fun totalCost(level: Int): Long = (2..level).sumOf { costFun?.invoke(it)?.toInt()?.toLong() ?: 0L }

        val totalCostMaxLevel: Long get() = totalCost(maxLevel)
    }

    private fun mountain(name: String, max: Int, exponent: Double, powder: Powder) =
        Perk(Tree.HOTM, name, max, { (it + 1.0).pow(exponent) }, powder)

    private fun forest(name: String, max: Int, exponent: Double) = Perk(Tree.HOTF, name, max, { (it + 1.0).pow(exponent) })

    private val perks: List<Perk> = listOf(
        mountain("Mining Speed", 50, 3.0, Powder.MITHRIL),
        mountain("Mining Fortune", 50, 3.05, Powder.MITHRIL),
        mountain("Titanium Insanium", 50, 3.1, Powder.MITHRIL),
        mountain("Luck of the Cave", 45, 3.07, Powder.MITHRIL),
        mountain("Efficient Miner", 100, 2.6, Powder.MITHRIL),
        mountain("Quick Forge", 20, 3.2, Powder.MITHRIL),
        mountain("Old-School", 20, 4.0, Powder.GEMSTONE),
        mountain("Professional", 140, 2.3, Powder.GEMSTONE),
        mountain("Mole", 200, 2.17883, Powder.GEMSTONE),
        mountain("Gem Lover", 20, 4.0, Powder.GEMSTONE),
        mountain("Seasoned Mineman", 100, 2.3, Powder.GEMSTONE),
        mountain("Fortunate Mineman", 50, 3.2, Powder.GEMSTONE),
        mountain("Blockhead", 20, 4.0, Powder.GEMSTONE),
        mountain("Keep It Cool", 50, 3.07, Powder.GEMSTONE),
        mountain("Lonesome Miner", 45, 3.07, Powder.GEMSTONE),
        mountain("Great Explorer", 20, 4.0, Powder.GEMSTONE),
        mountain("Powder Buff", 50, 3.2, Powder.GEMSTONE),
        mountain("Speedy Mineman", 50, 3.2, Powder.GEMSTONE),
        mountain("Subterranean Fisher", 40, 3.07, Powder.GEMSTONE),
        mountain("No Stone Unturned", 50, 3.05, Powder.GLACITE),
        mountain("Strong Arm", 100, 2.3, Powder.GLACITE),
        mountain("Steady Hand", 100, 2.6, Powder.GLACITE),
        mountain("Warm Heart", 50, 3.1, Powder.GLACITE),
        mountain("Surveyor", 20, 4.0, Powder.GLACITE),
        mountain("Metal Head", 20, 4.0, Powder.GLACITE),
        mountain("Rags to Riches", 50, 3.05, Powder.GLACITE),
        mountain("Eager Adventurer", 100, 2.3, Powder.GLACITE),
        mountain("Crystalline", 50, 3.3, Powder.GLACITE),
        mountain("Gifts from the Departed", 100, 2.45, Powder.GLACITE),
        Perk(Tree.HOTM, "Mining Master", 10, { (it + 7.0).pow(5.0) }, Powder.GLACITE),
        mountain("Dead Man's Chest", 50, 3.2, Powder.GLACITE),
        mountain("Vanguard Seeker", 50, 3.1, Powder.GLACITE),
        // Not bought with powder
        Perk(Tree.HOTM, "Sky Mall", 1),
        Perk(Tree.HOTM, "Precision Mining", 1),
        Perk(Tree.HOTM, "Front Loaded", 1),
        Perk(Tree.HOTM, "Daily Grind", 1),
        Perk(Tree.HOTM, "Daily Powder", 1),
        Perk(Tree.HOTM, "Mineshaft Mayhem", 1),
        Perk(Tree.HOTM, "Gemstone Infusion", 1),
        Perk(Tree.HOTM, "Miner's Blessing", 1),
        Perk(Tree.HOTM, "Pickobulus", 3),
        Perk(Tree.HOTM, "Mining Speed Boost", 3),
        Perk(Tree.HOTM, "Maniac Miner", 3),
        Perk(Tree.HOTM, "Sheer Force", 3),
        Perk(Tree.HOTM, "Tunnel Vision", 3),
        Perk(Tree.HOTM, CORE_OF_THE_MOUNTAIN, 10),

        forest("Sweep", 50, 3.0),
        forest("Foraging Fortune", 50, 3.105),
        forest("Strength Boost", 50, 3.1),
        forest("Speed Boost", 50, 3.1),
        forest("Luck of the Forest", 40, 3.07),
        Perk(Tree.HOTF, "Daily Wishes", 100, { 200.0 + it * 18.0 }),
        forest("250 Gifts", 40, 3.07),
        forest("Deep Waters", 50, 2.9),
        forest("Efficient Forager", 100, 2.6),
        forest("Collector", 50, 2.9),
        forest("Forest Strength", 50, 3.4),
        forest("Hunter's Luck", 50, 3.2),
        forest("Galatea's Might", 50, 3.2),
        forest("Essence Fortune", 50, 3.2),
        forest("Forest Speed", 50, 3.4),
        forest("Half Empty", 25, 4.1),
        forest("Ricochet", 10, 5.5),
        forest("Half Full", 25, 4.1),
        // Not bought with whispers
        Perk(Tree.HOTF, "Damage Boost", 2),
        Perk(Tree.HOTF, "Axe Toss", 2),
        Perk(Tree.HOTF, "Lottery", 2),
        Perk(Tree.HOTF, "Foraging Madness", 2),
        Perk(Tree.HOTF, "Early Bird", 2),
        Perk(Tree.HOTF, "Precision Cutting", 2),
        Perk(Tree.HOTF, "Monster Hunter", 2),
        Perk(Tree.HOTF, "Tree Whisperer", 2),
        Perk(Tree.HOTF, "Homing Axe", 2),
        Perk(Tree.HOTF, "Beekeeper", 2),
        Perk(Tree.HOTF, "Maniac Slicer", 2),
        Perk(Tree.HOTF, CENTER_OF_THE_FOREST, 5),
    )

    private const val CORE_OF_THE_MOUNTAIN = "Core of the Mountain"
    private const val CENTER_OF_THE_FOREST = "Center of the Forest"
    private val abilities = setOf("Pickobulus", "Mining Speed Boost", "Maniac Miner", "Sheer Force", "Tunnel Vision")

    private val byName: Map<Tree, Map<String, Perk>> = Tree.entries.associateWith { tree -> perks.filter { it.tree == tree }.associateBy { it.guiName } }

    /** The tree of the open menu, and its perks and heart by slot. */
    private var openTree: Tree? = null
    private var slots: Map<Int, Perk> = emptyMap()
    private var heartSlot = -1

    private val tokens = HashMap<Tree, Int>()

    /** What you have of each currency, by its name: "Gemstone Powder", "Forest Whispers", "Desert Whispers"… */
    private val currencies = HashMap<String, Long>()

    private val currencyPattern = Regex("""^((?:Mithril|Gemstone|Glacite) Powder|\w+ Whispers): ([\d,]+)""")

    /** The line under "Cost": "12 Gemstone Powder". */
    private val costLinePattern = Regex("""^([\d,]+) (.+)$""")
    private val enabledPattern = Regex("ENABLED|SELECTED")
    private val costPattern = Regex("Cost")

    /** "Level 5" or "Level 5/50" (the most it can reach). */
    private val levelLine = Regex("""^Level (\d+)(?:/(\d+))?.*""")

    /** Perks found in a menu that are not in [perks], by tree and name. */
    private val unknown = HashMap<Pair<Tree, String>, Perk>()

    @HandleEvent(onlyOnSkyblock = true)
    fun onOpen(event: InventoryOpenEvent) = read(event)

    @HandleEvent(onlyOnSkyblock = true)
    fun onUpdate(event: InventoryUpdatedEvent) = read(event)

    @HandleEvent
    fun onClose(event: InventoryCloseEvent) {
        openTree = null
        slots = emptyMap()
        heartSlot = -1
    }

    private fun read(event: InventoryEvent) {
        val title = event.cleanInventoryName.trim()
        val tree = Tree.entries.firstOrNull { title.startsWith(it.title) }
        openTree = tree
        if (tree == null) {
            slots = emptyMap()
            return
        }
        val names = byName.getValue(tree)
        val found = HashMap<Int, Perk>()
        var blueEgg = false
        for ((slot, stack) in event.items) {
            val name = stack.getCleanName().trim()
            if (name == tree.heart) {
                heartSlot = slot
                readHeart(tree, stack.getCleanLore().map { it.trim() })
                continue
            }
            val lore = stack.getLore()
            val clean = lore.map { it.removeColor().trim() }
            // The level line, "Level 5" or "Level 5/50", is one of the first lines; maxed perks may have none
            val levelIndex = clean.take(4).indexOfFirst { levelLine.matches(it) }
            // A perk the mod doesn't know (it has a level or a cost) is still read, with what its tooltip says
            val perk = names[name]
                ?: unknown.getOrPut(tree to name) { Perk(tree, name, 0).also { it.guessed = true } }
                    .takeIf { levelIndex >= 0 || clean.any { line -> costPattern.matches(line) } }
                ?: continue
            found[slot] = perk
            val isCore = name == CORE_OF_THE_MOUNTAIN || name == CENTER_OF_THE_FOREST
            if (!isCore && levelIndex < 0 && clean.lastOrNull()?.let { tree.notUnlocked.matches(it) } == true) {
                perk.rawLevel = 0
                perk.enabled = false
                perk.unlocked = false
                continue
            }
            perk.unlocked = true
            val match = if (levelIndex >= 0) levelLine.matchEntire(clean[levelIndex]) else null
            match?.groupValues?.get(2)?.toIntOrNull()?.let { perk.maxLevel = it }
            perk.rawLevel = if (match == null) {
                if (perk.guiName in abilities) 1 else perk.maxLevel
            } else {
                val level = match.groupValues[1].toInt()
                // A blue "Level" is the Blue Egg's +1
                val blue = tree.level.matchEntire(lore[levelIndex])?.groupValues?.get(1) == "b"
                if (tree == Tree.HOTM && blue && perk.guiName !in abilities) {
                    blueEgg = true
                    level - 1
                } else {
                    level
                }
            }
            perk.enabled = if (isCore) perk.rawLevel != 0 else clean.any { enabledPattern.containsMatchIn(it) }
        }
        // The Blue Egg adds a level to every perk but the core and the abilities (their level is the one they say)
        for (perk in found.values) {
            val egg = tree == Tree.HOTM && blueEgg && !isCore(perk) && perk.guiName !in abilities && perk.maxLevel > 1
            perk.effectiveLevel = if (egg) perk.rawLevel + 1 else perk.rawLevel
        }
        slots = found
    }

    private fun isCore(perk: Perk) = perk.guiName == CORE_OF_THE_MOUNTAIN || perk.guiName == CENTER_OF_THE_FOREST

    private fun readHeart(tree: Tree, lore: List<String>) {
        lore.firstNotNullOfOrNull { tree.tokens.find(it) }?.let { tokens[tree] = it.groupValues[1].toInt() }
        for (line in lore) {
            currencyPattern.find(line)?.let { currencies[it.groupValues[1]] = it.groupValues[2].replace(",", "").toLongOrNull() ?: 0 }
        }
    }

    // ---- Highlight and numbers on the slots

    private fun highlightOn(tree: Tree) = if (tree == Tree.HOTM) hotm.highlightEnabledPerks else hotf.highlightEnabledPerks
    private fun levelStackOn(tree: Tree) = if (tree == Tree.HOTM) hotm.levelStackSize else hotf.levelStackSize

    @HandleEvent(onlyOnSkyblock = true)
    fun onSlotBackground(event: SlotBackgroundEvent) {
        val tree = openTree ?: return
        if (!highlightOn(tree) || event.slot.container is net.minecraft.world.entity.player.Inventory) return
        val perk = slots[event.index] ?: return
        event.highlight(
            when {
                !perk.unlocked -> 0xAA555555.toInt()
                perk.enabled -> 0xAA55FF55.toInt()
                else -> return
            },
        )
    }

    @HandleEvent(onlyOnSkyblock = true)
    fun onSlotForeground(event: SlotForegroundEvent) {
        val tree = openTree ?: return
        if (!event.inMenu) return
        val index = event.slot.index
        val text = when {
            index == heartSlot -> (tokens[tree] ?: 0).takeIf { it > 0 }?.let { "§b$it" }
            levelStackOn(tree) -> slots[index]?.takeIf { it.unlocked && it.effectiveLevel > 0 && !isCore(it) }?.let { "§e${it.effectiveLevel}" }
            else -> null
        } ?: return
        val font = Minecraft.getInstance().font
        val pose = event.context.pose()
        pose.pushMatrix()
        val width = font.width(text)
        // Where the amount of an item goes; scaled down when wider than the slot
        if (width > 16) {
            val scale = 16f / width
            pose.translate(event.slot.x.toFloat(), event.slot.y + 16f - font.lineHeight * scale + 1)
            pose.scale(scale, scale)
            event.context.text(font, text, 0, 0, -1, true)
        } else {
            event.context.text(font, text, event.slot.x + 17 - width, event.slot.y + 9, -1, true)
        }
        pose.popMatrix()
    }

    // ---- Tooltip

    @HandleEvent(onlyOnSkyblock = true)
    fun onToolTip(event: ToolTipEvent) {
        val tree = openTree ?: return
        val spentOn = if (tree == Tree.HOTM) hotm.powderSpent else hotf.whispersSpent
        val currentOn = if (tree == Tree.HOTM) hotm.currentPowder else hotf.currentWhispers
        if (!spentOn && !currentOn) return
        val name = event.itemStack.getCleanName().trim()
        val perk = byName.getValue(tree)[name] ?: unknown[tree to name] ?: return
        if (perk.guessed) guessCost(perk, event.lines)
        if (perk.levelUpCost() == null) return
        val text = tree.currency

        if (spentOn && !perk.guessed && perk.maxLevel > 0) {
            val spent = perk.totalCost(perk.rawLevel)
            val max = perk.totalCostMaxLevel
            val label = "§7$text spent:"
            val line = if (perk.rawLevel == perk.maxLevel) {
                "$label §e${max.addSeparators()} §7(§aMax level§7)"
            } else {
                "$label §e${spent.addSeparators()}§7 / §e${max.addSeparators()}"
            }
            event.insertLine(2, line)
        }

        val indexOfCost = event.lines.indexOfFirst { costPattern.matches(it.removeColor().trim()) }
        if (indexOfCost == -1) return

        if (currentOn && perk.unlocked && !perk.isMaxLevel) {
            // The currency the cost line names (Gemstone Powder, Forest or Desert Whispers…), with its color
            val costLine = event.lines.getOrNull(indexOfCost + 1)
            val currency = costLine?.removeColor()?.trim()?.let { costLinePattern.find(it)?.groupValues?.get(2) }
            if (currency != null) {
                val color = Regex("§.").find(costLine)?.value ?: "§7"
                event.insertLine(indexOfCost + 2, " ")
                event.insertLine(indexOfCost + 3, "§7You have")
                event.insertLine(indexOfCost + 4, "$color${(currencies[currency] ?: 0).addSeparators()} $currency")
            }
        }

        if (shiftDown()) {
            val target = if (perk.maxLevel > 0) min(perk.rawLevel + 10, perk.maxLevel) else perk.rawLevel + 10
            val cost = perk.totalCost(target) - perk.totalCost(perk.rawLevel)
            val levels = target - perk.rawLevel
            event.insertLine(indexOfCost + 2, "§7$text for $levels ${if (levels == 1) "level" else "levels"} §e${cost.addSeparators()}")
        }
    }

    /**
     * The cost of a perk the mod has no data of, from its tooltip: what the next level costs ("Cost" and the line under
     * it) fits the usual (level + 1)^x of the perks, which gives the cost of the levels after it.
     */
    private fun guessCost(perk: Perk, lines: List<String>) {
        perk.costFun = null
        val index = lines.indexOfFirst { costPattern.matches(it.removeColor().trim()) }
        if (index == -1 || perk.rawLevel < 1) return
        val cost = lines.getOrNull(index + 1)?.removeColor()?.trim()?.let { costLinePattern.find(it) }
            ?.groupValues?.get(1)?.replace(",", "")?.toDoubleOrNull()?.takeIf { it > 1 } ?: return
        val exponent = ln(cost) / ln(perk.rawLevel + 1.0)
        perk.costFun = { (it + 1.0).pow(exponent) }
    }

    private fun shiftDown(): Boolean = Minecraft.getInstance().hasShiftDown()
}
