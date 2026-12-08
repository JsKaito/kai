package com.kai.features.qol

import com.kai.Kai
import com.kai.api.event.HandleEvent
import com.kai.data.EnchantData
import com.kai.events.inventory.ToolTipEvent
import com.kai.module.KaiModule
import com.kai.utils.ApiUtils
import com.kai.utils.ItemUtils.getCleanLore
import com.kai.utils.ItemUtils.getExtraAttributes
import com.kai.utils.SkyBlockUtils
import net.minecraft.client.Minecraft
import java.util.concurrent.CompletableFuture

/**
 * Holding Shift over a weapon, tool or armor piece lists the enchantments it can still get: every enchantment of its
 * type (from NEU's constants/enchants.json) that it does not have, without the ones that clash with one it has.
 */
@KaiModule
object MissingEnchants {
    private const val URL = "https://raw.githubusercontent.com/NotEnoughUpdates/NotEnoughUpdates-REPO/master/constants/enchants.json"

    /** Enchantments of each item type ("SWORD", "FISHING ROD"…), and groups of enchantments that can't go together. */
    @Volatile private var byType: Map<String, List<String>> = emptyMap()
    @Volatile private var pools: List<Set<String>> = emptyList()

    private const val PER_LINE = 4

    init {
        CompletableFuture.runAsync {
            val json = ApiUtils.getJson(URL)?.asJsonObject ?: return@runAsync
            val mapping = mutableMapOf<String, String>()
            val ids = json.getAsJsonArray("enchant_mapping_id")
            val items = json.getAsJsonArray("enchant_mapping_item")
            if (ids != null && items != null) {
                for (i in 0 until minOf(ids.size(), items.size())) mapping[items[i].asString.lowercase()] = ids[i].asString.lowercase()
            }
            fun normal(name: String) = name.lowercase().let { mapping[it] ?: it }
            byType = json.getAsJsonObject("enchants")?.entrySet()?.associate { (type, list) ->
                type.replace('_', ' ') to list.asJsonArray.map { normal(it.asString) }.distinct()
            }.orEmpty()
            pools = json.getAsJsonArray("enchant_pools")?.map { pool -> pool.asJsonArray.map { normal(it.asString) }.toSet() }.orEmpty()
        }.exceptionally {
            Kai.logger.warn("Could not load the enchantments of each item type", it)
            null
        }
    }

    @HandleEvent
    fun onToolTip(event: ToolTipEvent) {
        if (!SkyBlockUtils.inSkyBlock || !Kai.config.inventory.tooltips.missingEnchants) return
        if (!com.kai.utils.compat.McCompat.isKeyDown(Kai.config.inventory.tooltips.missingEnchantsKey) || byType.isEmpty()) return
        val stack = event.itemStack
        val extra = stack.getExtraAttributes()
        if (extra.getStringOr("id", "") == "ENCHANTED_BOOK") return
        val type = typeOf(stack.getCleanLore()) ?: return
        val have = extra.getCompound("enchantments").orElse(null)?.keySet()?.map { it.lowercase() }?.toSet().orEmpty()
        val blocked = pools.filter { pool -> pool.any { it in have } }.flatten().toSet()
        val missing = byType[type].orEmpty().filter { it !in have && it !in blocked }
        if (missing.isEmpty()) return
        event.addLine("§7Missing enchantments:")
        missing.map(::display).chunked(PER_LINE).forEach { event.addLine(" §9" + it.joinToString("§7, §9")) }
    }

    /** The item type from the rarity line at the bottom of the lore ("LEGENDARY DUNGEON SWORD" is a SWORD). */
    private fun typeOf(lore: List<String>): String? {
        val line = lore.lastOrNull { it.isNotBlank() }?.trim()?.uppercase() ?: return null
        return byType.keys.filter { line.endsWith(" $it") }.maxByOrNull { it.length }
    }

    private fun display(name: String): String {
        EnchantData.byNbtName(name)?.let { enchant ->
            val color = if (enchant.type == EnchantData.Type.ULTIMATE) "§d§l" else ""
            return color + enchant.loreName.split(' ').joinToString(" ") { word -> word.replaceFirstChar { it.uppercase() } } + "§r"
        }
        val words = name.removePrefix("ultimate_").split('_').joinToString(" ") { word -> word.replaceFirstChar { it.uppercase() } }
        return if (name.startsWith("ultimate_")) "§d§l$words§r" else words
    }
}
