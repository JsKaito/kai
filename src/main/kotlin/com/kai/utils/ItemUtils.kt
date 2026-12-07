package com.kai.utils

import com.google.gson.JsonParser
import com.kai.utils.StringUtils.formattedText
import com.kai.utils.StringUtils.removeColor
import net.minecraft.core.component.DataComponents
import net.minecraft.nbt.CompoundTag
import net.minecraft.world.item.ItemStack

/**
 * Helpers to read SkyBlock data from items. Hypixel stores it in the item's custom data
 * (on 1.8 this was called ExtraAttributes).
 */
object ItemUtils {
    private val petRarities = listOf("COMMON", "UNCOMMON", "RARE", "EPIC", "LEGENDARY", "MYTHIC")

    /** The SkyBlock custom data of the item, or an empty tag. */
    fun ItemStack.getExtraAttributes(): CompoundTag =
        get(DataComponents.CUSTOM_DATA)?.copyTag() ?: CompoundTag()

    /** The raw SkyBlock item id, like "ASPECT_OF_THE_END" or "RUNE", or null for non-SkyBlock items. */
    fun ItemStack.getSkyBlockId(): String? =
        getExtraAttributes().getStringOr("id", "").takeIf { it.isNotEmpty() }

    /**
     * The item id in the NEU format SkyHanni uses, which tells apart items sharing one SkyBlock id:
     * - Enchanted books: "BANE_OF_ARTHROPODS;6"
     * - Runes: "BITE_RUNE;1"
     * - Pets: "TARANTULA;3" (the number is the rarity, 0 = common)
     * - Attribute shards: "ATTRIBUTE_SHARD_ARACHNO;1"
     * Other items return their normal SkyBlock id.
     */
    fun ItemStack.getInternalName(): String? {
        val extra = getExtraAttributes()
        val id = extra.getStringOr("id", "").takeIf { it.isNotEmpty() } ?: return null
        return when (id) {
            "ENCHANTED_BOOK" -> extra.singleEntry("enchantments")?.let { (name, level) -> "${name.uppercase()};$level" }
            "RUNE", "UNIQUE_RUNE" -> extra.singleEntry("runes")?.let { (name, level) -> "${name.uppercase()}_RUNE;$level" }
            "ATTRIBUTE_SHARD" -> extra.singleEntry("attributes")?.let { (name, level) -> "ATTRIBUTE_SHARD_${name.uppercase()};$level" }
            "PET" -> petInternalName(extra.getStringOr("petInfo", ""))
            else -> null
        } ?: id
    }

    /** The only key and int value of a compound inside the custom data, like enchantments {bane_of_arthropods: 6}. */
    private fun CompoundTag.singleEntry(key: String): Pair<String, Int>? {
        val compound = getCompound(key).orElse(null) ?: return null
        val name = compound.keySet().singleOrNull() ?: return null
        return name to compound.getIntOr(name, 1)
    }

    private fun petInternalName(petInfo: String): String? = runCatching {
        val json = JsonParser.parseString(petInfo).asJsonObject
        val type = json.get("type").asString
        val rarity = petRarities.indexOf(json.get("tier").asString)
        if (rarity < 0) null else "$type;$rarity"
    }.getOrNull()

    /** The unique id of the item, only on items that can be traded. */
    fun ItemStack.getItemUuid(): String? =
        getExtraAttributes().getStringOr("uuid", "").takeIf { it.isNotEmpty() }

    /** The item name with § color codes. Enchanted books use their enchantment, like "Bane of Arthropods VI". */
    fun ItemStack.getFormattedName(): String {
        if (getSkyBlockId() == "ENCHANTED_BOOK") {
            // The lore of some books (Chimera) starts with "Combinable in Anvil": the name comes from the enchantment
            getInternalName()?.let(::nameOfBook)?.let { return it }
        }
        return hoverName.formattedText()
    }

    private val bookIdPattern = Regex("([A-Z_]+);(\\d+)")
    private val romanNumerals = listOf("", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X")

    /**
     * The name of an enchanted book id like "ULTIMATE_CHIMERA;1" ("Chimera I"), or [saved] when the id is not a book
     * or [saved] is fine. A saved "Combinable in Anvil" is fixed too.
     */
    fun bookName(id: String, saved: String = ""): String {
        val match = bookIdPattern.matchEntire(id)
        if (match == null || (saved.isNotEmpty() && !saved.contains("Combinable"))) return saved.ifEmpty { id }
        return nameOfBook(id) ?: saved.ifEmpty { id }
    }

    private fun nameOfBook(id: String): String? {
        val match = bookIdPattern.matchEntire(id) ?: return null
        val ultimate = match.groupValues[1].startsWith("ULTIMATE_")
        val words = match.groupValues[1].removePrefix("ULTIMATE_").split("_")
            .joinToString(" ") { word -> word.lowercase().replaceFirstChar { it.uppercase() } }
        val level = match.groupValues[2].toInt().let { romanNumerals.getOrNull(it) ?: it.toString() }
        return (if (ultimate) "§d§l" else "§9") + "$words $level"
    }

    /** The item name without color codes. */
    fun ItemStack.getCleanName(): String = getFormattedName().removeColor()

    /** The lore lines (the tooltip below the name) with § color codes. */
    fun ItemStack.getLore(): List<String> =
        get(DataComponents.LORE)?.lines()?.map { it.formattedText() }.orEmpty()

    /** The lore lines without color codes. */
    fun ItemStack.getCleanLore(): List<String> = getLore().map { it.removeColor() }
}
