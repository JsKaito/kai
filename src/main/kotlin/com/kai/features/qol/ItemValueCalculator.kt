package com.kai.features.qol

import com.google.gson.JsonParser
import com.kai.data.EnchantData
import com.kai.data.ItemPriceApi
import com.kai.utils.ItemUtils.getExtraAttributes
import com.kai.utils.ItemUtils.getInternalName
import com.kai.utils.StringUtils.shortFormat
import net.minecraft.nbt.CompoundTag
import net.minecraft.world.item.ItemStack
import kotlin.math.pow

/**
 * Approximate value of an item with what was applied to it, like SkyHanni's Estimated Item Value: the lowest BIN
 * of the plain item plus the price of every upgrade read from its data (enchantments, recombobulator, potato books,
 * gemstones, scrolls, master stars, cosmetics, drill parts...). Upgrades that need the NEU repo (reforge stones,
 * dungeon star essence, gemstone slot unlocks) are not counted, so it is a lower bound.
 */
object ItemValueCalculator {
    class Part(val label: String, val value: Double)

    class Result(val base: Double, val parts: List<Part>) {
        val extras: Double = parts.sumOf { it.value }
        val total: Double get() = base + extras
    }

    private val gemTypes = setOf(
        "RUBY", "AMETHYST", "JADE", "SAPPHIRE", "AMBER", "TOPAZ", "JASPER", "OPAL", "AQUAMARINE", "CITRINE", "ONYX", "PERIDOT",
    )
    private val gemQualities = setOf("ROUGH", "FLAWED", "FINE", "FLAWLESS", "PERFECT")

    /** Flags that are one item when applied: data key to item id. */
    private val appliedOnce = listOf(
        "rarity_upgrades" to "RECOMBOBULATOR_3000",
        "art_of_war_count" to "THE_ART_OF_WAR",
        "artOfPeaceApplied" to "THE_ART_OF_PEACE",
        "jalapeno_count" to "JALAPENO_BOOK",
        "wood_singularity_count" to "WOOD_SINGULARITY",
        "divan_powder_coating" to "DIVAN_POWDER_COATING",
        "mithril_infusion" to "MITHRIL_INFUSION",
        "free_will" to "FREE_WILL",
        "stats_book" to "BOOK_OF_STATS",
    )

    /** Upgrades applied several times: data key to item id. */
    private val appliedCount = listOf(
        "wet_book_count" to "WET_BOOK",
        "farming_for_dummies_count" to "FARMING_FOR_DUMMIES",
        "levelable_overclocks" to "OVERCLOCKER_3000",
        "polarvoid" to "POLARVOID_BOOK",
        "bookworm_books" to "BOOKWORM_BOOK",
        "tuned_transmission" to "TRANSMISSION_TUNER",
        "mana_disintegrator_count" to "MANA_DISINTEGRATOR",
        "sack_pss" to "POCKET_SACK_IN_A_SACK",
    )

    private val masterStars = listOf("FIRST", "SECOND", "THIRD", "FOURTH", "FIFTH").map { "${it}_MASTER_STAR" }

    fun calculate(stack: ItemStack): Result? {
        val id = stack.getInternalName() ?: return null
        val extra = stack.getExtraAttributes()
        val parts = mutableListOf<Part>()
        val base = if (extra.getStringOr("id", "") == "ENCHANTED_BOOK") 0.0 else (ItemPriceApi.lowestBin(id) ?: 0.0)

        for ((key, itemId) in appliedOnce) {
            // Numbers and booleans count when they are not 0; anything else counts by being there
            if (key in extra.keySet() && extra.getDoubleOr(key, 1.0) != 0.0) addItem(parts, itemId, 1)
        }
        for ((key, itemId) in appliedCount) {
            val count = extra.getIntOr(key, 0)
            if (count > 0) addItem(parts, itemId, count)
        }
        if (extra.getBooleanOr("ethermerge", false)) {
            price("ETHERWARP_CONDUIT")?.let { conduit -> parts += Part("Etherwarp", conduit + (price("ETHERWARP_MERGER") ?: 0.0)) }
        }

        val potatoBooks = extra.getIntOr("hot_potato_count", 0)
        if (potatoBooks > 0) {
            addItem(parts, "HOT_POTATO_BOOK", potatoBooks.coerceAtMost(10))
            if (potatoBooks > 10) addItem(parts, "FUMING_POTATO_BOOK", potatoBooks - 10)
        }

        val stars = extra.getIntOr("upgrade_level", extra.getIntOr("dungeon_item_level", 0))
        if (stars > 5) masterStars.take((stars - 5).coerceAtMost(5)).forEach { addItem(parts, it, 1) }

        extra.getStringOr("power_ability_scroll", "").takeIf { it.isNotEmpty() }?.let { addItem(parts, it, 1) }
        extra.getStringOr("talisman_enrichment", "").takeIf { it.isNotEmpty() }?.let { addItem(parts, "TALISMAN_ENRICHMENT_$it", 1) }
        extra.getStringOr("skin", "").takeIf { it.isNotEmpty() }?.let { addItem(parts, it, 1) }
        extra.getStringOr("dye_item", "").takeIf { it.isNotEmpty() }?.let { addItem(parts, it, 1) }
        for (part in listOf("drill_part_upgrade_module", "drill_part_engine", "drill_part_fuel_tank")) {
            extra.getStringOr(part, "").takeIf { it.isNotEmpty() }?.let { addItem(parts, it.uppercase(), 1) }
        }
        for (part in listOf("line", "hook", "sinker")) {
            extra.getCompound(part).orElse(null)?.getStringOr("part", "")?.takeIf { it.isNotEmpty() }?.let { addItem(parts, it.uppercase(), 1) }
        }
        extra.getListOrEmpty("ability_scroll").let { list ->
            for (i in 0 until list.size) list.getStringOr(i, "").takeIf { it.isNotEmpty() }?.let { addItem(parts, it, 1) }
        }
        extra.getListOrEmpty("boosters").let { list ->
            for (i in 0 until list.size) list.getStringOr(i, "").takeIf { it.isNotEmpty() }?.let { addItem(parts, "${it.uppercase()}_BOOSTER", 1) }
        }
        if (!id.contains("_RUNE;")) {
            extra.getCompound("runes").orElse(null)?.let { runes ->
                runes.keySet().firstOrNull()?.let { addItem(parts, "${it.uppercase()}_RUNE;${runes.getIntOr(it, 1)}", 1) }
            }
        }
        addGemstones(extra, parts)
        addEnchantments(extra, parts)
        addPetExtras(extra, parts)

        return Result(base, parts)
    }

    private fun price(id: String): Double? = ItemPriceApi.getPrice(id)

    private fun addItem(parts: MutableList<Part>, id: String, amount: Int) {
        val each = price(id) ?: return
        val name = ItemPriceApi.nameOfId(id) ?: id.lowercase().split('_').joinToString(" ") { it.replaceFirstChar(Char::uppercase) }
        parts += Part(if (amount > 1) "${amount}x $name" else name, each * amount)
    }

    private fun addGemstones(extra: CompoundTag, parts: MutableList<Part>) {
        val gems = extra.getCompound("gems").orElse(null) ?: return
        val found = mutableMapOf<String, Int>()
        for (key in gems.keySet()) {
            if (key.endsWith("_gem") || key == "unlocked_slots") continue
            val quality = gems.getStringOr(key, "").ifEmpty { gems.getCompound(key).orElse(null)?.getStringOr("quality", "").orEmpty() }
            if (quality !in gemQualities) continue
            val rawType = key.substringBefore('_')
            val type = if (rawType in gemTypes) rawType else gems.getStringOr("${key}_gem", "")
            if (type !in gemTypes) continue
            found.merge("${quality}_${type}_GEM", 1, Int::plus)
        }
        for ((id, amount) in found) addItem(parts, id, amount)
    }

    /**
     * Each enchantment is valued as its enchanted book on the bazaar. A level that is not sold is made from the
     * highest level that is, doubling the price per level (two books of one level make the next one).
     */
    private fun addEnchantments(extra: CompoundTag, parts: MutableList<Part>) {
        val enchantments = extra.getCompound("enchantments").orElse(null) ?: return
        var total = 0.0
        var count = 0
        for (name in enchantments.keySet()) {
            // Efficiency over V comes from Silex, which is not sold as a book
            if (name == "efficiency") continue
            val level = if (EnchantData.isStacking(name)) 1 else enchantments.getIntOr(name, 1)
            val value = bookPrice(name.uppercase(), level) ?: continue
            total += value
            count++
        }
        if (total > 0) parts += Part("Enchantments ($count)", total)
    }

    private fun bookPrice(name: String, level: Int): Double? {
        for (from in level downTo (level - 5).coerceAtLeast(1)) {
            val price = ItemPriceApi.bazaarSellOffer("$name;$from") ?: ItemPriceApi.bazaarBuyOrder("$name;$from") ?: continue
            return price * 2.0.pow(level - from)
        }
        return null
    }

    private fun addPetExtras(extra: CompoundTag, parts: MutableList<Part>) {
        val info = extra.getStringOr("petInfo", "").takeIf { it.isNotEmpty() } ?: return
        val json = runCatching { JsonParser.parseString(info).asJsonObject }.getOrNull() ?: return
        json.get("heldItem")?.takeIf { !it.isJsonNull }?.asString?.let { addItem(parts, it, 1) }
        json.get("skin")?.takeIf { !it.isJsonNull }?.asString?.let { addItem(parts, "PET_SKIN_$it", 1) }
    }

    fun Double.coins(): String = shortFormat()
}
