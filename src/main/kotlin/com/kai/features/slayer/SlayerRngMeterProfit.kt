package com.kai.features.slayer

import com.google.gson.annotations.Expose
import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.data.InventoryData
import com.kai.data.ItemPriceApi
import com.kai.data.ProfileStorageData
import com.kai.data.SlayerApi
import com.kai.data.SlayerType
import com.kai.data.repo.RepoManager
import com.kai.events.RepositoryReloadEvent
import com.kai.events.chat.ChatMessageEvent
import com.kai.events.inventory.InventoryCloseEvent
import com.kai.events.inventory.InventoryEvent
import com.kai.events.inventory.InventoryOpenEvent
import com.kai.events.inventory.InventoryUpdatedEvent
import com.kai.events.inventory.ToolTipEvent
import com.kai.events.minecraft.SecondPassedEvent
import com.kai.events.skyblock.PurseChangeCause
import com.kai.events.skyblock.PurseChangeEvent
import com.kai.module.KaiModule
import com.kai.utils.ItemUtils.getCleanLore
import com.kai.utils.RegexUtils.matchMatcher
import com.kai.utils.SimpleTimeMark
import com.kai.utils.StringUtils.addSeparators
import com.kai.utils.StringUtils.parseNumber
import com.kai.utils.StringUtils.removeColor
import com.kai.utils.StringUtils.compactFormat
import com.kai.events.render.ContainerRenderEvent
import com.kai.utils.repopatterns.RepoPattern
import net.minecraft.world.item.ItemStack
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.time.Duration.Companion.seconds

/**
 * Profit of every item of a slayer's RNG Meter, shown in the item tooltips of the "<Slayer> RNG Meter" menu.
 *
 * How the slayer RNG Meter works (Hypixel SkyBlock wiki, "RNG Meters"):
 * - Every Tier III+ boss adds its Slayer XP to the meter (more with the Pity attribute, ×1.01 to ×1.10).
 * - The selected item drops with `base chance × (1 + min(2 × stored / required, 2))`, so up to 3×.
 * - Once stored ≥ required, the next boss drops it for sure. If it drops before, the meter goes back to 0.
 *
 * For each item, the average number of bosses until it drops follows from that, from an empty meter. Its profit is
 * its price minus what spawning those bosses costs; the other drops of those bosses are not counted.
 *
 * What the mod sees while playing makes it closer to the real thing, per slayer tier: the meter gain of a boss (from
 * the "RNG Meter - X Stored XP" chat line, with Pity, mayors and every other bonus in it) and the coins a quest cost
 * (with every discount in it). Until then, the base Slayer XP with the Pity level read from the Hunting Box and the normal
 * quest prices are used.
 */
@KaiModule
object SlayerRngMeterProfit {

    class Data {
        /** "REVENANT:5" -> meter XP of one boss of that tier, as last seen in chat. */
        @Expose
        val meterGain: MutableMap<String, Long> = mutableMapOf()

        /** "REVENANT:5" -> coins the last quest of that tier cost. */
        @Expose
        val spawnCost: MutableMap<String, Long> = mutableMapOf()

        /** "REVENANT" -> the last tier done of that slayer. */
        @Expose
        val lastTier: MutableMap<String, Int> = mutableMapOf()

        /** "REVENANT" -> the item selected in its RNG Meter, and the meter XP that fills it, as last seen in the menu. */
        @Expose
        val selectedItem: MutableMap<String, String> = mutableMapOf()

        @Expose
        val selectedRequired: MutableMap<String, Long> = mutableMapOf()

        /** "REVENANT" -> the Magic Find of the last boss drop message of that slayer. */
        @Expose
        val lastMagicFind: MutableMap<String, Int> = mutableMapOf()

        /** Level of the Pity attribute (Daemon Shard), read from the Hunting Box: +1% meter XP per level. */
        @Expose
        var pityLevel: Int = 0
    }

    private val data get() = ProfileStorageData.profileSpecific?.slayerRngMeter

    /**
     * REGEX-TEST: Pity V
     * REGEX-TEST: Pity 10
     */
    private val pityPattern by RepoPattern.pattern(
        "slayer.rngmeter.pity",
        ".*\\bPity (?<level>[IVX]+|\\d+)\\b.*",
    )

    /**
     * In the Hunting Box (or the attribute menu), the Pity attribute shows its level, like "Pity V": it is saved,
     * so the meter gain is right before the mod has seen one in chat.
     */
    private fun readPity(event: InventoryEvent) {
        val title = event.inventoryName.removeColor()
        if (!title.contains("Hunting Box") && !title.contains("Attribute")) return
        val level = event.items.values.flatMap { listOf(it.hoverName.string) + it.getCleanLore() }
            .mapNotNull { line ->
                pityPattern.matchMatcher(line.removeColor().trim()) {
                    val text = group("level")
                    text.toIntOrNull() ?: romanToInt(text)
                }
            }
            .maxOrNull() ?: return
        data?.pityLevel = level.coerceIn(0, 10)
    }

    /**
     * REGEX-TEST: RNG Meter - 1,234 Stored XP
     */
    private val storedXpPattern by RepoPattern.pattern(
        "slayer.rngmeter.stored",
        "\\s*RNG Meter - (?<xp>[\\d,.kKmM]+) Stored XP",
    )

    /**
     * REGEX-TEST: Slayer XP: 20,625/7,917
     * REGEX-TEST: ▬▬▬▬▬▬▬▬▬▬▬▬ 88,550/200k
     */
    private val meterXpPattern by RepoPattern.pattern(
        "slayer.rngmeter.lore.xp",
        ".*?(?<stored>\\d[\\d,.]*[kKmMbB]?)\\s*/\\s*(?<required>\\d[\\d,.]*[kKmMbB]?)\\s*",
    )

    /**
     * REGEX-TEST: Odds: RNGesus (0.0101%)
     * REGEX-TEST: Odds: Pray RNGesus (0.25% 0.4714%)
     */
    private val oddsPattern by RepoPattern.pattern(
        "slayer.rngmeter.lore.odds",
        "(?:Odds|Drop Chance|Chance).*\\((?<chance>[\\d.,]+)%.*",
    )

    /**
     * REGEX-TEST: Minimum: Tier IV
     */
    private val minimumTierPattern by RepoPattern.pattern(
        "slayer.rngmeter.lore.minimum",
        "Minimum: Tier (?<tier>[IV]+)",
    )

    // ---- Learning from play: meter gain and spawn cost ----

    private var lastStoredXp: Pair<SlayerType, Long>? = null
    private var pendingCost: Pair<Long, SimpleTimeMark>? = null

    @HandleEvent
    fun onChat(event: ChatMessageEvent) {
        val stored = storedXpPattern.matchMatcher(event.cleanMessage) { group("xp").parseNumber()?.toLong() } ?: return
        val type = SlayerApi.activeType ?: return
        val tier = SlayerApi.tier
        val last = lastStoredXp
        lastStoredXp = type to stored
        if (last == null || last.first != type || tier < 3) return
        val gain = stored - last.second
        // A drop empties the meter: that line says nothing about the gain of one boss
        if (gain > 0) data?.meterGain?.set(key(type, tier), gain)
    }

    /**
     * REGEX-TEST: RARE DROP! Scythe Blade (+341 ✯ Magic Find)
     * REGEX-TEST: VERY RARE DROP! (Digested Mosquito) (+450% ✯ Magic Find)
     * REGEX-TEST: CRAZY RARE DROP! Warden Heart
     */
    private val dropMessagePattern = Regex(
        """^(?:[A-Z]+ )*DROP! \(?(?<item>.+?)\)?(?: \(\+(?<mf>[\d,]+)%? ?\S? ?Magic Find\))?$""",
    )

    /** Any boss drop message shows the Magic Find the player had: it is saved for that slayer. */
    @HandleEvent
    fun onDropMessage(event: ChatMessageEvent) {
        val type = SlayerApi.activeType ?: return
        val match = dropMessagePattern.matchEntire(event.cleanMessage.trim()) ?: return
        findDrop(type, match.groups["item"]?.value ?: return) ?: return
        val magicFind = match.groups["mf"]?.value?.replace(",", "")?.toIntOrNull() ?: return
        data?.lastMagicFind?.set(type.name, magicFind)
    }

    /** The last Magic Find seen in a drop message of the slayer of an "<Slayer> RNG Meter" menu; null if it is not one or none seen yet. */
    fun magicFindOfMenu(menuName: String): Int? {
        val type = slayerOfMenu(menuName) ?: return null
        return data?.lastMagicFind?.get(type.name)
    }

    fun isSlayerMenu(menuName: String) = slayerOfMenu(menuName) != null

    @HandleEvent
    fun onPurseChange(event: PurseChangeEvent) {
        if (event.cause != PurseChangeCause.LOSE_SLAYER_QUEST_STARTED || event.coins >= 0) return
        pendingCost = (-event.coins).toLong() to SimpleTimeMark.now()
    }

    /** The scoreboard shows the new quest a moment after its coins were paid: the cost is saved for that tier then. */
    @HandleEvent
    fun onSecondPassed(event: SecondPassedEvent) {
        val type = SlayerApi.activeType ?: return
        val tier = SlayerApi.tier.takeIf { it > 0 } ?: return
        val data = data ?: return
        data.lastTier[type.name] = tier
        val (coins, time) = pendingCost ?: return
        if (time.passedSince() > 10.seconds) {
            pendingCost = null
            return
        }
        data.spawnCost[key(type, tier)] = coins
        pendingCost = null
    }

    private fun key(type: SlayerType, tier: Int) = "${type.name}:$tier"

    // ---- Drop data ----

    private class Drop(val id: String, val name: String, val amount: Double, val chances: Map<Int, Double>) {
        val minTier: Int get() = chances.keys.min()
    }

    private var drops: Map<SlayerType, List<Drop>> = loadDrops()

    @HandleEvent
    fun onRepoReload(event: RepositoryReloadEvent) {
        drops = loadDrops()
    }

    private fun loadDrops(): Map<SlayerType, List<Drop>> {
        val json = RepoManager.getConstant<SlayerProfitTracker.DropsJson>("SlayerProfitTrackerItems")
        return SlayerType.entries.associateWith { type ->
            val tiers = json?.slayers?.get(type.displayName)?.tiers.orEmpty()
            val byId = linkedMapOf<String, Pair<SlayerProfitTracker.DropsJson.Drop, MutableMap<Int, Double>>>()
            for ((tierText, list) in tiers) {
                val tier = tierText.toIntOrNull() ?: continue
                for (drop in list) {
                    if (drop.id.isEmpty()) continue
                    val chance = drop.chance.removeSuffix("%").toDoubleOrNull()?.div(100) ?: continue
                    byId.getOrPut(drop.id) { drop to mutableMapOf() }.second[tier] = chance
                }
            }
            byId.values.map { (drop, chances) ->
                val amount = drop.amount.substringBefore('-').toDoubleOrNull() ?: 1.0
                Drop(drop.id, drop.name, amount, chances)
            }
        }
    }

    private fun findDrop(type: SlayerType, name: String): Drop? {
        val list = drops[type].orEmpty()
        val clean = name.trim()
        return list.firstOrNull { it.name.equals(clean, ignoreCase = true) }
            ?: list.firstOrNull { it.name.equals("Enchanted Book ($clean)", ignoreCase = true) }
            ?: list.firstOrNull { clean.contains(it.name, ignoreCase = true) }
    }

    // ---- The numbers ----

    /** Base Slayer XP of one boss per tier, which is also its meter XP. Tiers I and II do not fill the meter. */
    private fun baseXp(type: SlayerType, tier: Int): Double = when (type) {
        SlayerType.VAMPIRE -> listOf(10.0, 25.0, 60.0, 120.0, 150.0)
        else -> listOf(5.0, 25.0, 100.0, 500.0, 1500.0)
    }.getOrElse(tier - 1) { 0.0 }

    /** The normal coin price of a quest. Bloodfiend quests cost Motes, not coins. */
    private fun baseCost(type: SlayerType, tier: Int): Double = when (type) {
        SlayerType.REVENANT, SlayerType.TARANTULA -> listOf(2_000.0, 7_500.0, 20_000.0, 50_000.0, 100_000.0)
        SlayerType.SVEN, SlayerType.VOID -> listOf(2_000.0, 7_500.0, 20_000.0, 50_000.0)
        SlayerType.INFERNO -> listOf(10_000.0, 25_000.0, 60_000.0, 150_000.0)
        SlayerType.VAMPIRE -> emptyList()
    }.getOrElse(tier - 1) { 0.0 }

    private fun meterGain(type: SlayerType, tier: Int): Pair<Double, Boolean> {
        if (tier < 3) return 0.0 to false
        data?.meterGain?.get(key(type, tier))?.let { return it.toDouble() to true }
        return baseXp(type, tier) * (1 + (data?.pityLevel ?: 0).coerceIn(0, 10) / 100.0) to false
    }

    private fun spawnCost(type: SlayerType, tier: Int): Double =
        data?.spawnCost?.get(key(type, tier))?.toDouble() ?: baseCost(type, tier)

    /**
     * Average number of bosses until the item drops, starting with [stored] meter XP: each boss rolls the boosted
     * chance, and once the meter is full the next boss drops it for sure.
     */
    private fun expectedBosses(chance: Double, required: Double, gain: Double, stored: Double = 0.0): Double {
        if (chance <= 0 && gain <= 0) return Double.POSITIVE_INFINITY
        if (gain <= 0 || required <= 0) return 1 / chance
        var survive = 1.0
        var expected = 0.0
        var boss = 0
        while (boss < MAX_BOSSES) {
            expected += survive
            val meter = stored + boss * gain
            if (meter >= required) break
            val rolled = min(1.0, chance * (1 + min(2 * meter / required, 2.0)))
            survive *= 1 - rolled
            if (survive < 1e-12) break
            boss++
        }
        return expected
    }

    private class Result(
        val slot: Int,
        /** Average coins per boss with this item selected: its price minus the spawn costs, over the bosses it takes. */
        val perBoss: Double?,
        /** Bosses until the meter is full from what is stored now, when it drops for sure. */
        val bossesToFill: Int?,
    )

    private var results = mapOf<String, Result>()
    private var bestSlot: Int? = null

    private fun slayerOfMenu(name: String): SlayerType? {
        val clean = name.removeColor()
        if (!clean.endsWith(" RNG Meter")) return null
        return SlayerType.getByName(clean.removeSuffix(" RNG Meter"))
    }

    @HandleEvent
    fun onInventoryOpen(event: InventoryOpenEvent) = read(event)

    @HandleEvent
    fun onInventoryUpdated(event: InventoryUpdatedEvent) = read(event)

    @HandleEvent
    fun onInventoryClose(event: InventoryCloseEvent) {
        results = emptyMap()
        bestSlot = null
    }

    private fun read(event: InventoryEvent) {
        readPity(event)
        results = emptyMap()
        bestSlot = null
        // Ironman profiles cannot buy or sell on the bazaar: the profit means nothing there
        if (Kai.config.general.ironmanMode) return
        val type = slayerOfMenu(event.inventoryName) ?: return
        // The stored XP is shared by every item of the meter
        val stored = event.items.values.firstNotNullOfOrNull { meterXp(it)?.first } ?: 0.0
        val found = mutableMapOf<String, Result>()
        for ((slot, stack) in event.items) {
            val name = stack.hoverName.string.removeColor().trim()
            val drop = findDrop(type, name) ?: continue
            val required = meterXp(stack)?.second ?: continue
            found[name] = compute(type, drop, stack, slot, required, stored)
        }
        results = found
        bestSlot = found.values.filter { it.perBoss != null }.maxByOrNull { it.perBoss!! }?.slot
    }

    /** The stored and required meter XP shown in an item's lore, like "88,550/200k". */
    private fun meterXp(stack: ItemStack): Pair<Double, Double>? {
        for (line in stack.getCleanLore()) {
            val match = meterXpPattern.matchMatcher(line.trim()) {
                val stored = group("stored").parseNumber() ?: return@matchMatcher null
                val required = group("required").parseNumber() ?: return@matchMatcher null
                stored to required
            }
            if (match != null) return match
        }
        return null
    }

    private fun compute(type: SlayerType, drop: Drop, stack: ItemStack, slot: Int, required: Double, stored: Double): Result {
        val lore = stack.getCleanLore()
        val maxTier = drop.chances.keys.max()
        // "Minimum: Tier IV" in the lore, or the lowest tier that drops it
        val minTier = lore.firstNotNullOfOrNull { line ->
            minimumTierPattern.matchMatcher(line.trim()) { romanToInt(group("tier")) }
        } ?: drop.minTier
        val tier = max(data?.lastTier?.get(type.name) ?: maxTier, minTier)
        // "Odds: Pray RNGesus (0.25% 0.4714%)": the first number is the base chance (crossed out once boosted)
        val chance = lore.firstNotNullOfOrNull { line ->
            oddsPattern.matchMatcher(line.trim()) { group("chance").replace(",", "").toDoubleOrNull()?.div(100) }
        } ?: drop.chances[tier] ?: drop.chances[maxTier] ?: 0.0
        val (gain, _) = meterGain(type, tier)
        val bosses = expectedBosses(chance, required, gain)
        val price = ItemPriceApi.getPrice(drop.id)?.times(drop.amount)
        val perBoss = price?.let { (it - bosses * spawnCost(type, tier)) / bosses }?.takeIf { !it.isNaN() && bosses.isFinite() }
        val toFill = if (gain > 0) ceil(max(0.0, required - stored) / gain).toInt() else null
        return Result(slot, perBoss, toFill)
    }

    @HandleEvent
    fun onToolTip(event: ToolTipEvent) {
        if (results.isEmpty()) return
        if (InventoryData.openInventoryName?.let(::slayerOfMenu) == null) return
        val result = results[event.itemStack.hoverName.string.removeColor().trim()] ?: return
        val perBoss = result.perBoss?.let { coins ->
            if (coins >= 0) "§6+${coins.compactFormat()}" else "§c${coins.compactFormat()}"
        } ?: "§8no price"
        event.addLine("")
        event.addLine("§7Profit per boss: $perBoss")
        result.bossesToFill?.let { event.addLine("§7Bosses to fill the meter: §e${it.addSeparators()}") }
    }

    /** The best item of the menu for profit per boss is marked green. */
    @HandleEvent
    fun onContainerRender(event: ContainerRenderEvent) {
        val slot = bestSlot ?: return
        if (InventoryData.openInventoryName?.let(::slayerOfMenu) == null) return
        event.highlightSlot(slot, BEST_COLOR)
    }

    private fun romanToInt(roman: String): Int? =
        listOf("I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X").indexOf(roman).takeIf { it >= 0 }?.plus(1)

    private const val BEST_COLOR = 0x8055FF55.toInt()
    private const val MAX_BOSSES = 200_000
}
