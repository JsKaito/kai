package com.kai.data

import com.kai.Kai
import com.kai.module.KaiModule
import com.kai.utils.ApiUtils
import java.util.concurrent.CompletableFuture

/**
 * Max level of every SkyBlock enchantment, from SkyHanni's repository (constants/Enchants.json), the same data
 * SkyHanni colors enchantments with. Loaded once when the game starts.
 */
@KaiModule
object EnchantData {
    private const val URL = "https://raw.githubusercontent.com/SkyHanniStudios/SkyHanni-REPO/main/constants/Enchants.json"

    enum class Type { NORMAL, ULTIMATE, STACKING }

    class Enchant(val loreName: String, val nbtName: String, val maxLevel: Int, val type: Type)

    /** By the name shown in the lore, in lower case ("bane of arthropods"). */
    private var byLoreName = mapOf<String, Enchant>()

    /** By the name in the item data ("bane_of_arthropods"). */
    private var byNbtName = mapOf<String, Enchant>()

    init {
        CompletableFuture.runAsync {
            val json = ApiUtils.getJson(URL)?.asJsonObject ?: return@runAsync
            val lore = mutableMapOf<String, Enchant>()
            val nbt = mutableMapOf<String, Enchant>()
            for (type in Type.entries) {
                val section = json.getAsJsonObject(type.name) ?: continue
                for ((key, value) in section.entrySet()) {
                    val obj = value.asJsonObject
                    val enchant = Enchant(
                        loreName = obj.get("loreName")?.asString ?: key,
                        nbtName = obj.get("nbtName")?.asString ?: key.replace(' ', '_'),
                        maxLevel = obj.get("maxLevel")?.asInt ?: 0,
                        type = type,
                    )
                    lore[key.lowercase()] = enchant
                    nbt[enchant.nbtName] = enchant
                }
            }
            byLoreName = lore
            byNbtName = nbt
            Kai.logger.info("Loaded ${nbt.size} enchantments")
        }
    }

    fun byLoreName(name: String): Enchant? = byLoreName[name.lowercase()]

    fun byNbtName(name: String): Enchant? = byNbtName[name]

    /** Stacking enchantments (Expertise, Compact...) gain levels by use: their value is the level I book. */
    fun isStacking(nbtName: String): Boolean = byNbtName[nbtName]?.type == Type.STACKING
}
