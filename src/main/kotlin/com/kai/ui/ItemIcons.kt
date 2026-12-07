package com.kai.ui

import com.kai.Kai
import net.minecraft.client.Minecraft
import net.minecraft.resources.Identifier

/**
 * Item icons bundled in the mod, taken from the Hypixel SkyBlock wiki.
 *
 * Each icon is a PNG in src/main/resources/assets/kai/textures/item/, named after the item id in lowercase
 * with ';' replaced by '_': "TARANTULA_WEB" -> tarantula_web.png, "BITE_RUNE;1" -> bite_rune_1.png.
 */
object ItemIcons {
    private val cache = mutableMapOf<String, Identifier?>()

    /** The icon of an item id, or null if the mod has no icon for it. */
    fun get(id: String): Identifier? = cache.getOrPut(id) {
        // Enchanted books ("LAPIDARY;1") share one book icon
        find(id) ?: if (enchantPattern.matches(id)) find("ENCHANTED_BOOK") else null
    }

    private val enchantPattern = Regex("[A-Z_]+;\\d+")

    private fun find(id: String): Identifier? {
        val path = "textures/item/${id.lowercase().replace(';', '_')}.png"
        val identifier = Identifier.tryBuild(Kai.MOD_ID, path) ?: return null
        return identifier.takeIf { Minecraft.getInstance().resourceManager.getResource(it).isPresent }
    }
}
