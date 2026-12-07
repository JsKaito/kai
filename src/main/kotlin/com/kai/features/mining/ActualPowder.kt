package com.kai.features.mining

import com.google.gson.annotations.Expose
import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.data.CurrentPet
import com.kai.data.ProfileStorageData
import com.kai.data.TabListData
import com.kai.events.chat.ChatMessageEvent
import com.kai.events.inventory.InventoryEvent
import com.kai.events.inventory.InventoryOpenEvent
import com.kai.events.inventory.InventoryUpdatedEvent
import com.kai.module.KaiModule
import com.kai.utils.ItemUtils.getCleanLore
import com.kai.utils.ItemUtils.getCleanName
import com.kai.utils.SkyBlockUtils
import com.kai.utils.StringUtils.addSeparators
import com.kai.utils.StringUtils.removeColor
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import java.util.Locale

/**
 * The real Gemstone Powder of a Crystal Hollows chest, like SkyHanni's ActualGemstonePowderDisplay. The chest message
 * says the base amount ("    Gemstone Powder x1,234"); the powder you really get is that times every bonus you have:
 * - Attribute shards: Atomized Crystals (+1% a level), Echo of Atomized (+2% of that a level) and Echo of Echoes (+5%
 *   of that a level), read from the Attribute Menu
 * - HOTM: Powder Buff (+1% a level, read from /hotm) plus the drill in your hand ("Grants +X% Gemstone Powder" and the
 *   Goblin Egg's "Earn +X% Powder from all sources"), added together
 * - 2x Powder event: x2 (tab list event widget, the event's chat messages, or the mining events data)
 * - Sky Mall "Gain +15% more Powder while mining" for that SkyBlock day: x1.15
 * - Legendary Scatha pet: +0.2% a level
 * The line becomes "Gemstone Powder x1,234 (x2,468)"; hovering it shows every bonus.
 */
@KaiModule
object ActualPowder {
    private val enabled get() = Kai.config.mining.misc.actualPowder

    class Data {
        /** Null until /hotm is opened. */
        @Expose var powderBuffLevel: Int? = null
        @Expose var powderBuffEnabled: Boolean = true

        /** Attribute name -> level, 0 when disabled. Empty until the Attribute Menu is opened. */
        @Expose val attributes: MutableMap<String, Int> = mutableMapOf()
    }

    private val data get() = ProfileStorageData.profileSpecific?.powderBonuses

    private const val HOLLOWS = "crystal_hollows"
    private const val ATOMIZED = "Atomized Crystals"
    private const val ECHO_ATOMIZED = "Echo of Atomized"
    private const val ECHO_ECHOES = "Echo of Echoes"
    private val powderAttributes = setOf(ATOMIZED, ECHO_ATOMIZED, ECHO_ECHOES)

    private val chestPowderPattern = Regex("^ {4}Gemstone Powder x(?<amount>[\\d,]+)$")
    private val drillBasePattern = Regex("Grants \\+(?<bonus>\\d+)% Gemstone Powder")
    private val drillUpgradePattern = Regex("Earn \\+(?<bonus>\\d+)% Powder from all sources")
    private val levelPattern = Regex("^Level (?<level>\\d+)")
    private val attributeNamePattern = Regex("^(?<name>.+?) (?<tier>[IVXL]+)$")
    private val skyMallPowder = "Gain +15% more Powder while mining."
    private val skyMallChatPattern = Regex("^New buff: (?<perk>.+)$")
    private val doublePowderChatPattern = Regex("2X POWDER (?<state>STARTED|ENDED)!")
    private const val DOUBLE_POWDER_MILLIS = 15 * 60_000L

    /** SkyBlock days last 20 minutes from this moment: the Sky Mall perk changes with each. */
    private const val SKYBLOCK_EPOCH = 1_560_275_700_000L
    private const val SKYBLOCK_DAY = 20 * 60_000L

    /** Whether today's Sky Mall perk is the powder one, and until when that is known. */
    private var skyMallPowderActive = false
    private var skyMallKnownUntil = 0L
    private var doublePowderUntil = 0L

    private fun nextSkyBlockDay(now: Long): Long = SKYBLOCK_EPOCH + ((now - SKYBLOCK_EPOCH) / SKYBLOCK_DAY + 1) * SKYBLOCK_DAY

    // ---- Reading the bonuses

    @HandleEvent(onlyOnSkyblock = true)
    fun onInventoryOpen(event: InventoryOpenEvent) = readMenu(event)

    @HandleEvent(onlyOnSkyblock = true)
    fun onInventoryUpdated(event: InventoryUpdatedEvent) = readMenu(event)

    private fun readMenu(event: InventoryEvent) {
        val title = event.cleanInventoryName.trim()
        when {
            title == "Heart of the Mountain" -> readHotm(event)
            title.endsWith("Attribute Menu") -> readAttributes(event)
        }
    }

    /** Powder Buff's level and whether it is on, and today's Sky Mall perk. */
    private fun readHotm(event: InventoryEvent) {
        val data = data ?: return
        for (stack in event.items.values) {
            val lore = stack.getCleanLore().map { it.trim() }
            when (stack.getCleanName().trim()) {
                "Powder Buff" -> {
                    val level = lore.firstNotNullOfOrNull { levelPattern.find(it) }?.groups?.get("level")?.value?.toIntOrNull()
                    // Locked perks show no level
                    data.powderBuffLevel = level ?: 0
                    data.powderBuffEnabled = lore.any { it == "ENABLED" || it == "SELECTED" }
                }
                "Sky Mall" -> {
                    val on = lore.any { it == "ENABLED" || it == "SELECTED" }
                    val start = lore.indexOf("Your Current Effect")
                    val effect = if (start < 0) "" else lore.drop(start + 1).takeWhile { it.isNotBlank() }.joinToString(" ") { it.removePrefix("■").trim() }
                    if (start >= 0 || !on) {
                        skyMallPowderActive = on && effect.contains(skyMallPowder)
                        skyMallKnownUntil = nextSkyBlockDay(System.currentTimeMillis())
                    }
                }
            }
        }
    }

    /** The three attributes that add powder: their level, or 0 when disabled ("Enabled: No"). */
    private fun readAttributes(event: InventoryEvent) {
        val data = data ?: return
        for (stack in event.items.values) {
            val match = attributeNamePattern.find(stack.getCleanName().trim()) ?: continue
            val name = match.groups["name"]!!.value
            if (name !in powderAttributes) continue
            val enabled = stack.getCleanLore().none { it.trim() == "Enabled: No" }
            data.attributes[name] = if (enabled) roman(match.groups["tier"]!!.value) else 0
        }
    }

    private fun roman(text: String): Int {
        val values = mapOf('I' to 1, 'V' to 5, 'X' to 10, 'L' to 50)
        var total = 0
        for (i in text.indices) {
            val value = values.getValue(text[i])
            val next = text.getOrNull(i + 1)?.let { values.getValue(it) } ?: 0
            total += if (value < next) -value else value
        }
        return total
    }

    @HandleEvent(onlyOnSkyblock = true)
    fun onChat(event: ChatMessageEvent) {
        val clean = event.cleanMessage
        skyMallChatPattern.find(clean.trim())?.let {
            skyMallPowderActive = it.groups["perk"]!!.value.trim() == skyMallPowder
            skyMallKnownUntil = nextSkyBlockDay(System.currentTimeMillis())
            return
        }
        doublePowderChatPattern.find(clean)?.let {
            doublePowderUntil = if (it.groups["state"]!!.value == "STARTED") System.currentTimeMillis() + DOUBLE_POWDER_MILLIS else 0L
            return
        }
        if (!enabled || SkyBlockUtils.currentIsland != HOLLOWS) return
        val amount = chestPowderPattern.find(clean)?.groups?.get("amount")?.value?.replace(",", "")?.toIntOrNull() ?: return
        replace(event, amount)
    }

    private fun doublePowderActive(): Boolean {
        if (System.currentTimeMillis() < doublePowderUntil) return true
        if (TabListData.lines.any { it.removeColor().contains("Mining Event: 2x Powder", ignoreCase = true) }) return true
        return MiningEventTracker.isRunning("2x Powder", HOLLOWS)
    }

    // ---- The multiplier

    /** One bonus: a name, how much it adds (0.15 = +15%), and the bonuses it is made of. */
    private class Factor(val name: String, val bonus: Double, val parts: List<Factor> = emptyList()) {
        val multiplier: Double get() = 1.0 + bonus
    }

    private fun factors(): List<Factor> = buildList {
        val data = data

        val atomized = (data?.attributes?.get(ATOMIZED) ?: 0) / 100.0
        val echoAtomized = atomized * (data?.attributes?.get(ECHO_ATOMIZED) ?: 0) * 2 / 100.0
        val echoEchoes = echoAtomized * (data?.attributes?.get(ECHO_ECHOES) ?: 0) * 5 / 100.0
        val attributes = listOf(
            Factor("$ATOMIZED [${data?.attributes?.get(ATOMIZED) ?: 0}]", atomized),
            Factor("$ECHO_ATOMIZED [${data?.attributes?.get(ECHO_ATOMIZED) ?: 0}]", echoAtomized),
            Factor("$ECHO_ECHOES [${data?.attributes?.get(ECHO_ECHOES) ?: 0}]", echoEchoes),
        ).filter { it.bonus > 0 }
        if (attributes.isNotEmpty()) add(Factor("Attribute Bonus", attributes.sumOf { it.bonus }, attributes))

        val hotm = mutableListOf<Factor>()
        val buff = if (data?.powderBuffEnabled == true) data.powderBuffLevel ?: 0 else 0
        if (buff > 0) hotm += Factor("Powder Buff", buff / 100.0)
        val held = Minecraft.getInstance().player?.mainHandItem
        if (held != null && !held.isEmpty) {
            val lore = held.getCleanLore()
            val base = lore.sumOf { line -> drillBasePattern.find(line)?.groups?.get("bonus")?.value?.toInt() ?: 0 }
            val egg = lore.sumOf { line -> drillUpgradePattern.find(line)?.groups?.get("bonus")?.value?.toInt() ?: 0 }
            if (base > 0) hotm += Factor("Drill Base", base / 100.0)
            if (egg > 0) hotm += Factor("Goblin Egg", egg / 100.0)
        }
        if (hotm.isNotEmpty()) add(Factor("HOTM Powder Buffs", hotm.sumOf { it.bonus }, hotm))

        if (doublePowderActive()) add(Factor("2x Powder Event", 1.0))
        if (skyMallPowderActive && System.currentTimeMillis() < skyMallKnownUntil) add(Factor("Sky Mall", 0.15))

        val pet = CurrentPet.pet
        if (pet != null && pet.name == "Scatha" && pet.legendary && pet.level > 0) {
            add(Factor("[Lvl ${pet.level}] Scatha", 0.2 * pet.level / 100.0))
        }
    }

    private fun replace(event: ChatMessageEvent, amount: Int) {
        val factors = factors()
        val total = factors.fold(1.0) { acc, factor -> acc * factor.multiplier }
        val actual = (amount * total).toInt()
        val hover = buildList {
            add("§7Base Powder: §e${amount.addSeparators()}")
            add("")
            add("§7Total Multiplier: §6x${format(total)}")
            for (factor in factors) {
                add("§7└ ${factor.name}: §ax${format(factor.multiplier)}")
                factor.parts.forEach { add("§8  └ ${it.name}: §2${percent(it.bonus)}") }
            }
            add("")
            add("§7Actual Powder: §d${actual.addSeparators()}")
            val data = data
            if (data?.powderBuffLevel == null) add("§8Open §e/hotm §8to count Powder Buff and Sky Mall.")
            if (data == null || data.attributes.isEmpty()) add("§8Open the §eAttribute Menu §8to count the powder attributes.")
        }
        val text = if (total > 1.0) {
            "    §dGemstone Powder §8x${amount.addSeparators()} §7(§dx${actual.addSeparators()}§7)"
        } else {
            "    §dGemstone Powder §8x${amount.addSeparators()}"
        }
        event.replacement = Component.literal(text).withStyle {
            it.withHoverEvent(HoverEvent.ShowText(Component.literal(hover.joinToString("\n"))))
        }
    }

    private fun format(value: Double) = String.format(Locale.US, "%.2f", value).trimEnd('0').trimEnd('.')

    private fun percent(value: Double): String {
        val percent = value * 100
        return "+" + String.format(Locale.US, "%.2f", percent).trimEnd('0').trimEnd('.') + "%"
    }
}
