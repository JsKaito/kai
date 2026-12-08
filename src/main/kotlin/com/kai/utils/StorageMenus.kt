package com.kai.utils

import com.kai.utils.StringUtils.removeColor
import net.minecraft.client.gui.screens.Screen

/**
 * Hypixel's storage menus: the Storage overview, Ender Chest pages and backpacks. Mods like Enhanced Storage draw
 * over them, so the mod's own widgets (inventory buttons, side panels) stay out of them.
 */
object StorageMenus {
    private val backpack = Regex(".*Backpack.*Slot #\\d+.*")

    fun isStorage(screen: Screen?): Boolean {
        val title = screen?.title?.string?.removeColor()?.trim() ?: return false
        return title == "Storage" || title.startsWith("Storage (") || title.startsWith("Ender Chest") || backpack.matches(title)
    }
}
