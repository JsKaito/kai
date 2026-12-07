package com.kai.config.features.qol

import com.google.gson.annotations.Expose
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorDropdown
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

/** Colors of the enchantments in item tooltips by how close they are to their max level. */
class EnchantColorsConfig {
    @Expose
    @ConfigOption(name = "Enabled", desc = "Color maxed enchantments and the ones one level below max.")
    @ConfigEditorBoolean
    var enabled: Boolean = true

    @Expose
    @ConfigOption(name = "Maxed Color", desc = "Color of enchantments at their max level.")
    @ConfigEditorDropdown
    var maxColor: TextColor = TextColor.GOLD

    @Expose
    @ConfigOption(name = "Semi-Maxed Color", desc = "Color of enchantments one level below their max.")
    @ConfigEditorDropdown
    var nearMaxColor: TextColor = TextColor.YELLOW

    /** The Minecraft text colors. */
    enum class TextColor(private val displayName: String, val code: String) {
        BLACK("Black", "§0"),
        DARK_BLUE("Dark Blue", "§1"),
        DARK_GREEN("Dark Green", "§2"),
        DARK_AQUA("Dark Aqua", "§3"),
        DARK_RED("Dark Red", "§4"),
        DARK_PURPLE("Dark Purple", "§5"),
        GOLD("Gold", "§6"),
        GRAY("Gray", "§7"),
        DARK_GRAY("Dark Gray", "§8"),
        BLUE("Blue", "§9"),
        GREEN("Green", "§a"),
        AQUA("Aqua", "§b"),
        RED("Red", "§c"),
        LIGHT_PURPLE("Pink", "§d"),
        YELLOW("Yellow", "§e"),
        WHITE("White", "§f"),
        ;

        override fun toString() = "$code$displayName"
    }
}
