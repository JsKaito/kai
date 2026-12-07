package com.kai.config.features.mining

import com.google.gson.annotations.Expose
import com.kai.config.core.Position
import io.github.notenoughupdates.moulconfig.annotations.ConfigEditorBoolean
import io.github.notenoughupdates.moulconfig.annotations.ConfigLink
import io.github.notenoughupdates.moulconfig.annotations.ConfigOption

class MiningEventConfig {
    @Expose
    @ConfigOption(name = "Enabled", desc = "Show the upcoming Dwarven Mines and Crystal Hollows events.")
    @ConfigEditorBoolean
    var enabled: Boolean = false

    @Expose
    @ConfigOption(name = "Outside Mining Islands", desc = "Also show it on other islands.")
    @ConfigEditorBoolean
    var outsideMining: Boolean = false

    @Expose
    @ConfigLink(owner = MiningEventConfig::class, field = "enabled")
    val position: Position = Position(345, 40)
}
