package com.kai.config.features.fishing

import com.google.gson.annotations.Expose
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

/** Rare sea creatures, after SkyHanni's rare catches: your own catches, the ones near you, then cocoons. */
class RareCatchesConfig {
    @Expose
    @ConfigOption(name = "Alert (Own Sea Creatures)", desc = "Show an alert with the creature's name when you catch a rare sea creature.")
    @ConfigEditorBoolean
    var alertOwnCatches: Boolean = true

    @Expose
    @ConfigOption(name = "Play Sound Alert", desc = "Play a sound with the alert.")
    @ConfigEditorBoolean
    var playSound: Boolean = true

    @Expose
    @ConfigOption(name = "Announce to Party", desc = "Tell your party when you catch a rare sea creature.")
    @ConfigEditorBoolean
    var announceRareInParty: Boolean = false

    @Expose
    @ConfigOption(name = "Cocooned Alert", desc = "Show an alert when a rare sea creature is cocooned.")
    @ConfigEditorBoolean
    var cocoonTitle: Boolean = true

    @Expose
    @ConfigOption(name = "Share Cocoon in Party", desc = "Tell your party when a rare sea creature is cocooned.")
    @ConfigEditorBoolean
    var cocoonShareInParty: Boolean = false
}
