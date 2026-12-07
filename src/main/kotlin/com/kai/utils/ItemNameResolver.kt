package com.kai.utils

import com.kai.data.ItemAddManager
import com.kai.utils.StringUtils.removeColor

/**
 * Turns an item name from a chat message into its SkyBlock id, for loot messages that only give names:
 * - "Fine Onyx Gemstone" -> FINE_ONYX_GEM
 * - "Enchanted Book (Lapidary I)" or "Lapidary I" (with [books]) -> LAPIDARY;1
 * - "Titanic Experience Bottle" -> TITANIC_EXP_BOTTLE, "Nadeshiko Dye" -> DYE_NADESHIKO
 * - a few names that do not follow the rule, then "Name In Caps" -> NAME_IN_CAPS
 */
object ItemNameResolver {
    private val gemstonePattern = Regex("(Rough|Flawed|Fine|Flawless|Perfect) (\\w+) Gemstone")
    private val bookPattern = Regex("Enchanted Book \\((.+) ([IVX]+)\\)")
    private val enchantPattern = Regex("(.+) ([IVX]+)")
    private val bottlePattern = Regex("(Colossal |Titanic |Grand |)Experience Bottle")

    private val exceptions = mapOf(
        "Divan's Alloy" to "DIVAN_ALLOY",
        "Pickonimbus 2000" to "PICKONIMBUS",
        "Goblin Egg" to "GOBLIN_EGG",
        "Green Goblin Egg" to "GOBLIN_EGG_GREEN",
        "Red Goblin Egg" to "GOBLIN_EGG_RED",
        "Yellow Goblin Egg" to "GOBLIN_EGG_YELLOW",
        "Blue Goblin Egg" to "GOBLIN_EGG_BLUE",
        "Bob-omb" to "BOB_OMB",
        "Jungle Heart" to "JUNGLE_HEART",
        "FTX 3070" to "FTX_3070",
        "Prehistoric Egg" to "PREHISTORIC_EGG",
    )

    /** [books]: plain "Name IV" is an enchanted book (in places that only give books like that). */
    fun toId(rawName: String, books: Boolean = false): String {
        val name = rawName.removeColor().trim()
        exceptions[name]?.let { return it }
        gemstonePattern.matchEntire(name)?.let { return "${it.groupValues[1]}_${it.groupValues[2]}_GEM".uppercase() }
        bottlePattern.matchEntire(name)?.let { return "${it.groupValues[1].trim().uppercase()}_EXP_BOTTLE".removePrefix("_") }
        if (name.endsWith(" Dye")) return "DYE_" + caps(name.removeSuffix(" Dye"))
        bookPattern.matchEntire(name)?.let { match -> bookId(match.groupValues[1], match.groupValues[2])?.let { return it } }
        if (books) enchantPattern.matchEntire(name)?.let { match -> bookId(match.groupValues[1], match.groupValues[2])?.let { return it } }
        return ItemAddManager.nameToId(name)
    }

    private fun bookId(enchant: String, roman: String): String? {
        val level = ROMAN.indexOf(roman).takeIf { it >= 0 }?.plus(1) ?: return null
        return "${caps(enchant)};$level"
    }

    private fun caps(text: String) = text.trim().uppercase().replace("'", "").replace("-", "_").replace(" ", "_")

    private val ROMAN = listOf("I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X")
}
