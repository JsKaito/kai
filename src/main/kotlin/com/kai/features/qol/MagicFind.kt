package com.kai.features.qol

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.data.InventoryData
import com.kai.events.inventory.ToolTipEvent
import com.kai.features.slayer.SlayerRngMeterProfit
import com.kai.module.KaiModule
import com.kai.utils.ChatUtils
import com.kai.utils.StringUtils.removeColor
import java.math.BigDecimal
import java.math.MathContext
import kotlin.math.min
import kotlin.math.roundToLong

/**
 * Drop chances and Magic Find. Magic Find raises a chance by 1% of its value per point: 300 MF makes it 4 times as
 * likely. The fractions are also added to the odds in the RNG Meter menus, for every RNG Meter (slayers, dungeons...).
 */
@KaiModule
object MagicFind {
    private val config get() = Kai.config.rngAnimations.rngMeterWarning

    /** [chance] (0 to 1) with [magicFind] points, at most 100%. */
    fun withMagicFind(chance: Double, magicFind: Int): Double = min(1.0, chance * (1 + magicFind / 100.0))

    /** A chance (0 to 1) as a percentage with 4 significant digits, like "0.4714". */
    fun percent(chance: Double): String {
        if (chance <= 0) return "0"
        return BigDecimal(chance * 100).round(MathContext(4)).stripTrailingZeros().toPlainString()
    }

    /** A chance (0 to 1) as "1/212". */
    fun fraction(chance: Double): String {
        if (chance <= 0) return "never"
        return "1/" + String.format("%,d", (1 / chance).roundToLong().coerceAtLeast(1))
    }

    /** "0.25", "0.25%" (a percentage) or "1/400" -> the chance from 0 to 1. */
    fun parseChance(text: String): Double? {
        val clean = text.trim().replace(",", "")
        if ('/' in clean) {
            val (top, bottom) = clean.split('/', limit = 2).map { it.trim().toDoubleOrNull() ?: return null }
            return if (bottom > 0 && top > 0) top / bottom else null
        }
        return clean.removeSuffix("%").trim().toDoubleOrNull()?.takeIf { it > 0 }?.div(100)
    }

    /** The calculator of the config screen: the result for what is typed, or a hint while something is missing. */
    fun describe(chanceText: String, magicFindText: String): String {
        if (chanceText.isBlank() || magicFindText.isBlank()) return "§7Fill in the drop chance and your Magic Find."
        val chance = parseChance(chanceText) ?: return "§cThe drop chance must be like 0.25, 0.25% or 1/400."
        val magicFind = magicFindText.replace(",", "").trim().removeSuffix("%").toDoubleOrNull()?.toInt()
            ?: return "§cThe Magic Find must be a number."
        val boosted = withMagicFind(chance, magicFind)
        return "§7With §b$magicFind MF§7: §a${percent(boosted)}% §8(${fraction(boosted)})"
    }

    /** `/kaimf <chance> <magic find>`: the answer goes to the chat. */
    fun calculate(arguments: String) {
        val parts = arguments.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val chance = parts.getOrNull(0)?.let(::parseChance)
        val magicFind = parts.getOrNull(1)?.replace(",", "")?.removeSuffix("%")?.toDoubleOrNull()?.toInt()
        if (chance == null || magicFind == null || parts.size != 2) {
            ChatUtils.chat("§cUse §e/kaimf <chance> <magic find>§c. The chance can be §e0.25§c, §e0.25%§c or §e1/400§c.")
            return
        }
        val boosted = withMagicFind(chance, magicFind)
        ChatUtils.chat(
            "§7Chance §e${percent(chance)}% §8(${fraction(chance)})§7 with §b$magicFind MF§7: " +
                "§a${percent(boosted)}% §8(${fraction(boosted)})",
        )
    }

    private val oddsLinePattern = Regex("""^(?:Odds|Drop Chance|Chance)\b.*\d%.*""")
    private val percentPattern = Regex("""(\d[\d,.]*)%""")

    /**
     * In an RNG Meter menu, the line under "Odds: ... (0.25% 0.4714%)" with the same chances as fractions. With the
     * item selected the meter boosts the odds: the first number is crossed out and so is its fraction.
     */
    @HandleEvent
    fun onToolTip(event: ToolTipEvent) {
        val menu = InventoryData.openInventoryName?.removeColor() ?: return
        if (!menu.contains("RNG Meter", ignoreCase = true)) return
        val slayerMenu = SlayerRngMeterProfit.isSlayerMenu(menu)
        val lines = event.lines
        for (index in lines.indices.reversed()) {
            val clean = lines[index].removeColor().trim()
            if (!oddsLinePattern.matches(clean)) continue
            val chances = percentPattern.findAll(clean)
                .mapNotNull { it.groupValues[1].replace(",", "").toDoubleOrNull()?.div(100) }
                .filter { it > 0 }.toList()
            if (chances.isEmpty()) continue
            val text = if (chances.size == 1) {
                "§7Odds: §b${fraction(chances[0])}"
            } else {
                "§7Odds: §m${fraction(chances.first())}§r §b${chances.drop(1).joinToString("§7, §b") { fraction(it) }}"
            }
            // The chance that counts is the last one: with the item selected, the one boosted by the meter
            if (slayerMenu) {
                val magicFind = SlayerRngMeterProfit.magicFindOfMenu(menu)
                event.insertLine(
                    index + 1,
                    if (magicFind == null) {
                        "§7Your chance: §8drop anything from this slayer to learn your Magic Find"
                    } else {
                        val yours = withMagicFind(chances.last(), magicFind)
                        "§7Your chance §8($magicFind MF)§7: §a${percent(yours)}% §8(${fraction(yours)})"
                    },
                )
            }
            if (config.rngMeterFractions) event.insertLine(index + 1, text)
        }
    }
}
