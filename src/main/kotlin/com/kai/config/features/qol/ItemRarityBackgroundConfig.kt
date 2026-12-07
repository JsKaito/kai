package com.kai.config.features.qol

import com.google.gson.annotations.Expose
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorSlider
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

class ItemRarityBackgroundConfig {
    @Expose
    @ConfigOption(name = "Enabled", desc = "Show the rarity color behind items in menus and your inventory.")
    @ConfigEditorBoolean
    var enabled: Boolean = true

    @Expose
    @ConfigOption(name = "Opacity", desc = "How strong the color is.")
    @ConfigEditorSlider(minValue = 0.1f, maxValue = 1f, minStep = 0.05f)
    var opacity: Float = 0.5f

    @Expose
    @ConfigOption(name = "Show In Hotbar", desc = "Also show it in your hotbar.")
    @ConfigEditorBoolean
    var showInHotbar: Boolean = true

    @Expose
    @ConfigOption(name = "Show On Pets", desc = "Also show it behind pets.")
    @ConfigEditorBoolean
    var showOnPets: Boolean = true
}
