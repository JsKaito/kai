package com.kai.config.features.qol

import com.google.gson.annotations.Expose
import com.mojang.blaze3d.platform.InputConstants
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorKeybind
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

/** Help with item tooltips. */
class TooltipsConfig {
    @Expose
    @ConfigOption(name = "Scrollable Tooltips", desc = "Hold the Scroll Key over an item and use the mouse wheel to move its description up and down.")
    @ConfigEditorBoolean
    var scrollableTooltips: Boolean = true

    @Expose
    @ConfigOption(name = "Scroll Key", desc = "The key to hold while scrolling a tooltip.")
    @ConfigEditorKeybind(defaultKey = InputConstants.KEY_LALT)
    var scrollKey: Int = InputConstants.KEY_LALT

    @Expose
    @ConfigOption(name = "Missing Enchantments", desc = "Hold the Missing Enchantments Key over a weapon, tool or armor piece to list the enchantments it can still get.")
    @ConfigEditorBoolean
    var missingEnchants: Boolean = true

    @Expose
    @ConfigOption(name = "Missing Enchantments Key", desc = "The key to hold to see the missing enchantments.")
    @ConfigEditorKeybind(defaultKey = InputConstants.KEY_LSHIFT)
    var missingEnchantsKey: Int = InputConstants.KEY_LSHIFT

    @Expose
    @ConfigOption(name = "Museum Donations", desc = "Say in the tooltip of items that can go to the museum whether you have donated them. Learned when you open your museum.")
    @ConfigEditorBoolean
    var museumDonations: Boolean = true
}
