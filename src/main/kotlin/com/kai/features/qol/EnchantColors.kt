package com.kai.features.qol

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.data.EnchantData
import com.kai.events.inventory.ToolTipEvent
import com.kai.module.KaiModule
import com.kai.utils.SkyBlockUtils
import net.minecraft.network.chat.Component

/**
 * Colors the enchantments of item tooltips by their level, like SkyHanni's enchant parsing: the colors of the
 * config when the enchantment is at its max level, or one level below. The max levels come from [EnchantData].
 */
@KaiModule
object EnchantColors {
    private val config get() = Kai.config.inventory.enchantColors

    /** A line made only of enchantments ("§9Sharpness VII, §9Critical VI"), maybe with stacking progress after. */
    private val enchantLinePattern = Regex(
        "^(?:(?:§.)*[A-Za-z][A-Za-z '-]+ (?:[IVXLCDM]+|[0-9]+)(?:(?:§r)?, |$| (?:§r)?§8\\d{1,3}(?:[,.]\\d{1,3})*[kKmMbB]?))+$",
    )

    /** One enchantment of such a line, with the color codes before it. */
    private val enchantPattern = Regex(
        "(?<=^|, )(?<codes>(?:§.)*)(?<name>[A-Za-z][A-Za-z '-]+) (?<level>[IVXLCDM]+|[0-9]+)(?=(?:§r)?, |$| (?:§r)?§8)",
    )

    private val MAX_COLOR get() = config.maxColor.code
    private val NEAR_MAX_COLOR get() = config.nearMaxColor.code

    @HandleEvent
    fun onToolTip(event: ToolTipEvent) {
        if (!SkyBlockUtils.inSkyBlock || !config.enabled) return
        val lines = event.lines
        for ((index, line) in lines.withIndex()) {
            // The first line is the item name, never a list of enchantments
            if (index == 0 || !enchantLinePattern.matches(line)) continue
            var changed = false
            val recolored = enchantPattern.replace(line) { match ->
                val color = colorFor(match.groups["name"]!!.value, match.groups["level"]!!.value) ?: return@replace match.value
                changed = true
                val bold = if (match.groups["codes"]!!.value.contains("§l")) "§l" else ""
                "$color$bold${match.groups["name"]!!.value} ${match.groups["level"]!!.value}"
            }
            if (changed) event.toolTip[index] = Component.literal(recolored)
        }
    }

    private fun colorFor(name: String, levelText: String): String? {
        val enchant = EnchantData.byLoreName(name) ?: return null
        if (enchant.type == EnchantData.Type.ULTIMATE) return null
        val level = levelText.toIntOrNull() ?: romanToInt(levelText) ?: return null
        val max = enchant.maxLevel
        return when {
            max <= 0 -> null
            level >= max -> MAX_COLOR
            max >= 2 && level == max - 1 -> NEAR_MAX_COLOR
            else -> null
        }
    }

    private fun romanToInt(text: String): Int? {
        val values = mapOf('I' to 1, 'V' to 5, 'X' to 10, 'L' to 50, 'C' to 100, 'D' to 500, 'M' to 1000)
        var total = 0
        for (i in text.indices) {
            val value = values[text[i]] ?: return null
            val next = text.getOrNull(i + 1)?.let { values[it] } ?: 0
            total += if (value < next) -value else value
        }
        return total
    }
}
