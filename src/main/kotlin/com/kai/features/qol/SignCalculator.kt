package com.kai.features.qol

import com.kai.Kai
import com.kai.utils.MathExpression
import com.kai.utils.SkyBlockUtils
import com.kai.utils.StringUtils.addSeparators
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import java.util.Locale
import kotlin.math.roundToLong

/**
 * Math in the number signs of SkyBlock (bazaar amounts, prices, bids, /gfs amounts...), like Skyblocker's input
 * calculator: type "3s+10" or "1.5m/4" and the result shows above the sign. When the sign is closed, the result is
 * what Hypixel gets, as if the number had been typed.
 */
object SignCalculator {

    /** Line 2 of a number sign is only "^" ("^^^^^^^^^^^^^^^", "^^^^^^"), or the bazaar flip marker. */
    private val markerPattern = Regex("\\^{6,}|\\^\\^Flipping\\^\\^")

    private fun isNumberSign(lines: Array<String>): Boolean {
        if (!SkyBlockUtils.inSkyBlock || lines.size < 4) return false
        if (!markerPattern.matches(lines[1].trim())) return false
        // Search signs (recipes, shards, bestiary) and name signs take text, not numbers
        val hint = lines[2].trim()
        return !hint.endsWith("your") && !hint.endsWith("query") && hint != "Enter name"
    }

    private fun isPrice(lines: Array<String>): Boolean = lines.drop(2).any { it.contains("price", ignoreCase = true) }

    /** The text the sign will send instead of the typed one, or null to keep it. */
    private fun result(lines: Array<String>): String? {
        val input = lines[0].trim().removePrefix("=")
        if (input.isEmpty() || MathExpression.isPlainNumber(input) || input.equals("lbin", ignoreCase = true)) return null
        val value = runCatching { MathExpression.evaluate(input) }.getOrNull() ?: return null
        val text = if (isPrice(lines)) {
            val rounded = (value * 100).roundToLong() / 100.0
            if (rounded % 1.0 == 0.0) rounded.toLong().toString() else String.format(Locale.US, "%.2f", rounded)
        } else {
            value.roundToLong().toString()
        }
        return text.take(15)
    }

    /** Called while the sign screen is drawn: the result above the sign. */
    @JvmStatic
    fun render(context: GuiGraphicsExtractor, lines: Array<String>, screenWidth: Int) {
        if (!isNumberSign(lines)) return
        val input = lines[0].trim().removePrefix("=")
        if (input.isEmpty() || MathExpression.isPlainNumber(input) || input.equals("lbin", ignoreCase = true)) return
        val font = Minecraft.getInstance().font
        val text = try {
            val value = MathExpression.evaluate(input)
            val shown = if (isPrice(lines)) value else value.roundToLong().toDouble()
            "§a$input §7= §e${shown.addSeparators()}"
        } catch (e: MathExpression.Error) {
            "§c${e.message}"
        }
        context.text(font, text, screenWidth / 2 - font.width(text) / 2, 55, -1, true)
    }

    /** Called just before the sign is sent: the first line becomes the result. */
    @JvmStatic
    fun apply(lines: Array<String>) {
        if (!isNumberSign(lines)) return
        result(lines)?.let { lines[0] = it }
    }

    /** Whether Enter should close the sign (any sign) instead of going to the next line. */
    @JvmStatic
    fun closesWithEnter(lines: Array<String>): Boolean = true
}
