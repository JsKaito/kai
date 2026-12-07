package com.kai.config.features.mining

import com.google.gson.annotations.Expose
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

/** The perk helpers of /hotm, like SkyHanni's. Your unused tokens are always shown on the heart. */
class HotmConfig {
    @Expose
    @ConfigOption(name = "Enable Highlight", desc = "Highlight enabled perks in green.")
    @ConfigEditorBoolean
    var highlightEnabledPerks: Boolean = true

    @Expose
    @ConfigOption(name = "Show Level", desc = "Show the level of each perk as its item amount.")
    @ConfigEditorBoolean
    var levelStackSize: Boolean = true

    @Expose
    @ConfigOption(name = "Powder Spent", desc = "Show the powder spent on a perk in its tooltip. Hold Shift for the powder of the next 10 levels.")
    @ConfigEditorBoolean
    var powderSpent: Boolean = true

    @Expose
    @ConfigOption(name = "Current Powder", desc = "Show the powder you have in the tooltip of a perk.")
    @ConfigEditorBoolean
    var currentPowder: Boolean = true
}

/** The perk helpers of /hotf, like SkyHanni's. Your unused tokens are always shown on the heart. */
class HotfConfig {
    @Expose
    @ConfigOption(name = "Enable Highlight", desc = "Highlight enabled perks in green.")
    @ConfigEditorBoolean
    var highlightEnabledPerks: Boolean = true

    @Expose
    @ConfigOption(name = "Show Level", desc = "Show the level of each perk as its item amount.")
    @ConfigEditorBoolean
    var levelStackSize: Boolean = true

    @Expose
    @ConfigOption(name = "Whispers Spent", desc = "Show the whispers spent on a perk in its tooltip. Hold Shift for the whispers of the next 10 levels.")
    @ConfigEditorBoolean
    var whispersSpent: Boolean = true

    @Expose
    @ConfigOption(name = "Current Whispers", desc = "Show the whispers you have in the tooltip of a perk.")
    @ConfigEditorBoolean
    var currentWhispers: Boolean = true
}
