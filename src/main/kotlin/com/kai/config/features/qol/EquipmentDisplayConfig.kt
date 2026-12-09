package com.kai.config.features.qol

import com.google.gson.annotations.Expose
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

class EquipmentDisplayConfig {
    @Expose
    @ConfigOption(
        name = "Enabled",
        desc = "Show your equipment (necklace, cloak, belt and gloves) in a panel to the right of your inventory. " +
            "Open /equipment once to load it. Click a slot to open /equipment.",
    )
    @ConfigEditorBoolean
    var enabled: Boolean = true
}
