package com.kai.config.features.qol

import com.google.gson.annotations.Expose
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

/** The pets menu. */
class EquippedPetConfig {
    @Expose
    @ConfigOption(name = "Equipped Pet", desc = "Highlight your equipped pet in green.")
    @ConfigEditorBoolean
    var enabled: Boolean = true

    @Expose
    @ConfigOption(name = "Pet Level", desc = "Show the level of each pet on its icon.")
    @ConfigEditorBoolean
    @com.kai.config.core.Independent
    var showLevel: Boolean = true

    @Expose
    @ConfigOption(name = "Pet Candy", desc = "Mark pets that were given Pet Candy with a red diamond.")
    @ConfigEditorBoolean
    @com.kai.config.core.Independent
    var candyIndicator: Boolean = true

}
