package com.kai.utils

import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import java.util.Optional

object StringUtils {
    private val colorCodePattern = "(?i)§[0-9a-fk-or]".toRegex()
    private val separatorFormat = DecimalFormat("#,##0.##", DecimalFormatSymbols(Locale.US))

    /** Removes all § color and format codes. */
    fun String.removeColor(): String = replace(colorCodePattern, "")

    private val itemSymbolPattern = Regex("^[^\\p{L}\\p{N}\\[(]+")

    /**
     * An item name without the symbol in front that some items have in game (gemstones: "⸕ Fine Amber Gemstone"),
     * which commands like /gfs and /bz and the official item list do not know.
     */
    fun String.removeItemSymbol(): String = trim().replace(itemSymbolPattern, "").trim()

    /**
     * Converts a [Component] into a legacy string with § codes, like Hypixel messages looked on 1.8.
     * This is the format most regex patterns are written against.
     */
    fun Component.formattedText(): String {
        val builder = StringBuilder()
        visit({ style, text ->
            if (text.isNotEmpty()) {
                builder.append(style.toLegacyCodes())
                builder.append(text)
            }
            Optional.empty<Unit>()
        }, Style.EMPTY)
        return builder.toString()
    }

    // RGB value of each vanilla color -> its legacy § code
    private val legacyColorCodes = mapOf(
        0x000000 to '0', 0x0000AA to '1', 0x00AA00 to '2', 0x00AAAA to '3',
        0xAA0000 to '4', 0xAA00AA to '5', 0xFFAA00 to '6', 0xAAAAAA to '7',
        0x555555 to '8', 0x5555FF to '9', 0x55FF55 to 'a', 0x55FFFF to 'b',
        0xFF5555 to 'c', 0xFF55FF to 'd', 0xFFFF55 to 'e', 0xFFFFFF to 'f',
    )

    private fun Style.toLegacyCodes(): String = buildString {
        val code = color?.let { legacyColorCodes[it.value and 0xFFFFFF] }
        append(code?.let { "§$it" } ?: "§r")
        if (isBold) append("§l")
        if (isItalic) append("§o")
        if (isUnderlined) append("§n")
        if (isStrikethrough) append("§m")
        if (isObfuscated) append("§k")
    }

    /** 1234567 -> "1,234,567" */
    fun Number.addSeparators(): String = separatorFormat.format(this)

    /** 1234567 -> "1.2M" */
    fun Number.shortFormat(): String {
        val value = toDouble()
        val abs = kotlin.math.abs(value)
        return when {
            abs >= 1_000_000_000 -> "%.1fB".format(Locale.US, value / 1_000_000_000)
            abs >= 1_000_000 -> "%.1fM".format(Locale.US, value / 1_000_000)
            abs >= 1_000 -> "%.1fk".format(Locale.US, value / 1_000)
            else -> separatorFormat.format(value)
        }.replace(".0", "")
    }

    /**
     * The number format of the trackers, with the unit joined to the number:
     * - under 1,000: the plain number, "950"
     * - thousands: no decimals, "3k", "228k"
     * - millions: one decimal, "2.4M", and "2M" when the decimal is 0
     * - billions (from 1,000 million): two decimals, "1.25B", without trailing zeros ("1.5B", "2B")
     * Negative numbers keep their sign: "-228k".
     */
    fun Number.compactFormat(): String {
        val value = toDouble()
        val sign = if (value < 0) "-" else ""
        val abs = kotlin.math.abs(value)
        // Rounding can push a number into the next unit (999,600 is "1000k"), so pick the unit after rounding
        val thousands = kotlin.math.round(abs / 1_000)
        val millions = kotlin.math.round(abs / 100_000) / 10
        return sign + when {
            millions >= 1_000 -> "%.2f".format(Locale.US, abs / 1_000_000_000).trimDecimals() + "B"
            thousands >= 1_000 -> "%.1f".format(Locale.US, abs / 1_000_000).trimDecimals() + "M"
            abs >= 1_000 -> "${thousands.toLong()}k"
            else -> separatorFormat.format(kotlin.math.round(abs))
        }
    }

    /** "2.0" -> "2", "1.50" -> "1.5", "1.25" -> "1.25" */
    private fun String.trimDecimals(): String = if ('.' in this) trimEnd('0').trimEnd('.') else this

    /** "1,234.5" / "1.2k" / "3M" -> number, or null if it cannot be parsed. */
    fun String.parseNumber(): Double? {
        val clean = removeColor().replace(",", "").trim().lowercase()
        if (clean.isEmpty()) return null
        val multiplier = when (clean.last()) {
            'k' -> 1_000.0
            'm' -> 1_000_000.0
            'b' -> 1_000_000_000.0
            else -> 1.0
        }
        val number = if (multiplier == 1.0) clean else clean.dropLast(1)
        return number.toDoubleOrNull()?.times(multiplier)
    }
}
